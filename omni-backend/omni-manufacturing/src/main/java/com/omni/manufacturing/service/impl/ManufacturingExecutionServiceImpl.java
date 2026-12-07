package com.omni.manufacturing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.manufacturing.client.DemandSupplyClients;
import com.omni.manufacturing.client.FinancePostingClient;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.BatchReturnSource;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.MaterialBatchAllocation;
import com.omni.manufacturing.entity.ManufacturingBatchGenealogy;
import com.omni.manufacturing.entity.ManufacturingCompletion;
import com.omni.manufacturing.entity.ManufacturingCostAllocation;
import com.omni.manufacturing.entity.ManufacturingCostCollection;
import com.omni.manufacturing.entity.ManufacturingIssuePlan;
import com.omni.manufacturing.entity.ManufacturingMaterialAction;
import com.omni.manufacturing.entity.ManufacturingQcResult;
import com.omni.manufacturing.entity.ManufacturingRouting;
import com.omni.manufacturing.entity.ManufacturingRoutingOperation;
import com.omni.manufacturing.entity.ManufacturingWoOperation;
import com.omni.manufacturing.entity.ManufacturingWorkCenter;
import com.omni.manufacturing.entity.ManufacturingWorkCenterRate;
import com.omni.manufacturing.entity.ManufacturingWorkOrder;
import com.omni.manufacturing.mapper.ManufacturingBatchGenealogyMapper;
import com.omni.manufacturing.mapper.ManufacturingCompletionMapper;
import com.omni.manufacturing.mapper.ManufacturingCostAllocationMapper;
import com.omni.manufacturing.mapper.ManufacturingCostCollectionMapper;
import com.omni.manufacturing.mapper.ManufacturingIssuePlanMapper;
import com.omni.manufacturing.mapper.ManufacturingMaterialActionMapper;
import com.omni.manufacturing.mapper.ManufacturingQcResultMapper;
import com.omni.manufacturing.mapper.ManufacturingRoutingMapper;
import com.omni.manufacturing.mapper.ManufacturingRoutingOperationMapper;
import com.omni.manufacturing.mapper.ManufacturingWoOperationMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkCenterMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkCenterRateMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkOrderMapper;
import com.omni.manufacturing.service.ManufacturingExecutionService;
import com.omni.manufacturing.service.ManufacturingOperationCostService;
import feign.FeignException;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 工单执行服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManufacturingExecutionServiceImpl implements ManufacturingExecutionService {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String QUALITY_METRIC = "omni.manufacturing.quality.decisions";

    private static final TypeReference<List<MaterialBatchAllocation>> MATERIAL_ALLOCATIONS = new TypeReference<>() {};
    private static final TypeReference<List<BatchReturnSource>> RETURN_SOURCES = new TypeReference<>() {};

    private final ManufacturingWorkOrderMapper workOrderMapper;
    private final ManufacturingIssuePlanMapper issuePlanMapper;
    private final ManufacturingRoutingMapper routingMapper;
    private final ManufacturingRoutingOperationMapper routingOperationMapper;
    private final ManufacturingWoOperationMapper woOperationMapper;
    private final ManufacturingMaterialActionMapper materialActionMapper;
    private final ManufacturingQcResultMapper qcResultMapper;
    private final ManufacturingCompletionMapper completionMapper;
    private final ManufacturingBatchGenealogyMapper genealogyMapper;
    private final ManufacturingWorkCenterRateMapper rateMapper;
    private final ManufacturingCostCollectionMapper costCollectionMapper;
    private final ManufacturingCostAllocationMapper costAllocationMapper;
    private final DemandSupplyClients.InventoryClient inventoryClient;
    private final FinancePostingClient financePostingClient;
    private final ObjectMapper objectMapper;
    private final ManufacturingWorkCenterMapper workCenterMapper;
    private final ManufacturingOperationCostService operationCostService;

    @Value("${omni.manufacturing.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    @Value("${omni.manufacturing.currency-code:CNY}")
    private String currencyCode = "CNY";

    /** 仅对已启用独立质检的试点租户校验工单执行与质检职责分离。 */
    @Value("${omni.manufacturing.independent-quality-tenant-id:0}")
    private long independentQualityTenantId;

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingExecutionDtos.WorkOrderView> workOrders() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return workOrderMapper.selectList(new LambdaQueryWrapper<ManufacturingWorkOrder>()
                        .eq(ManufacturingWorkOrder::getTenantId, tenantId)
                        .orderByDesc(ManufacturingWorkOrder::getId))
                .stream().map(workOrder -> view(tenantId, workOrder)).toList();
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingExecutionDtos.WorkOrderView workOrder(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return view(tenantId, requireWorkOrder(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.WorkOrderView release(
            Long id, ManufacturingExecutionDtos.ReleaseRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = requireWorkOrder(tenantId, id);
        if ("CANCELLED".equals(workOrder.getStatus()) || "CLOSED".equals(workOrder.getStatus())) {
            throw new BusinessException(409, "工单状态不允许下达");
        }
        if (!"CREATED".equals(workOrder.getStatus())) {
            return view(tenantId, workOrder);
        }
        snapshotOperations(tenantId, workOrder);
        workOrder.setStatus("RELEASED");
        workOrderMapper.updateById(workOrder);
        return view(tenantId, requireWorkOrder(tenantId, id));
    }

    private void snapshotOperations(Long tenantId, ManufacturingWorkOrder workOrder) {
        if (workOrder.getBomVersionId() == null) {
            return;
        }
        ManufacturingRouting routing = routingMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingRouting>()
                        .eq(ManufacturingRouting::getTenantId, tenantId)
                        .eq(ManufacturingRouting::getBomId, workOrder.getBomVersionId())
                        .eq(ManufacturingRouting::getStatus, "PUBLISHED")
                        .last("LIMIT 1"));
        if (routing == null) {
            return;
        }
        for (ManufacturingRoutingOperation source : routingOperationMapper.selectList(
                new LambdaQueryWrapper<ManufacturingRoutingOperation>()
                        .eq(ManufacturingRoutingOperation::getTenantId, tenantId)
                        .eq(ManufacturingRoutingOperation::getRoutingId, routing.getId())
                        .orderByAsc(ManufacturingRoutingOperation::getOperationNo))) {
            ManufacturingWoOperation operation = new ManufacturingWoOperation();
            operation.setTenantId(tenantId);
            operation.setWorkOrderId(workOrder.getId());
            operation.setOperationNo(source.getOperationNo());
            operation.setOperationName(source.getOperationName());
            operation.setWorkCenterId(source.getWorkCenterId());
            operation.setSetupMinutes(source.getSetupMinutes());
            operation.setRunMinutesPerUnit(source.getRunMinutesPerUnit());
            operation.setStatus("PENDING");
            operation.setConfirmedQty(BigDecimal.ZERO);
            operation.setConfirmedMinutes(BigDecimal.ZERO);
            operation.setVersion(0);
            operation.setDeleted(0);
            operation.setCreateBy("manufacturing");
            operation.setUpdateBy("manufacturing");
            try {
                woOperationMapper.insert(operation);
            } catch (DuplicateKeyException ignored) {
                // 重复下达不重复快照
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.WorkOrderView issue(
            Long id, ManufacturingExecutionDtos.IssueRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        requireExecutable(workOrder);
        Map<String, ManufacturingIssuePlan> plans = new LinkedHashMap<>();
        for (ManufacturingIssuePlan plan : issuePlanMapper.selectList(
                new LambdaQueryWrapper<ManufacturingIssuePlan>()
                        .eq(ManufacturingIssuePlan::getTenantId, tenantId)
                        .eq(ManufacturingIssuePlan::getWorkOrderId, workOrder.getId()))) {
            plans.put(plan.getComponentSkuCode(), plan);
        }
        List<ManufacturingMaterialAction> prepared = new ArrayList<>();
        Map<Long, BigDecimal> newQuantities = new LinkedHashMap<>();
        Map<Long, BigDecimal> plannedBySku = new LinkedHashMap<>();
        for (int index = 0; index < request.getLines().size(); index++) {
            ManufacturingExecutionDtos.MaterialLine line = request.getLines().get(index);
            ManufacturingIssuePlan plan = plans.get(line.getComponentSkuCode());
            if (plan == null) {
                throw new BusinessException(409,
                        "组件不在领料计划: " + line.getComponentSkuCode());
            }
            BigDecimal quantity = materialQuantity(line.getQuantity(), "领料数量");
            String sourceActionId = materialActionId(request.getActionId(), index);
            ManufacturingMaterialAction existing = materialActionMapper.selectOne(
                    new LambdaQueryWrapper<ManufacturingMaterialAction>()
                            .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                            .eq(ManufacturingMaterialAction::getSourceActionId, sourceActionId)
                            .last("LIMIT 1"));
            if (existing != null) {
                requireMaterialReplay(existing, workOrder, "ISSUE", request.getWarehouseCode(),
                        line.getComponentSkuCode(), line.getBatchNo(), quantity, null);
                prepared.add(existing);
                continue;
            }
            newQuantities.merge(plan.getComponentSkuId(), quantity, BigDecimal::add);
            plannedBySku.put(plan.getComponentSkuId(), plan.getPlannedQty());
            prepared.add(null);
        }
        for (Map.Entry<Long, BigDecimal> entry : newQuantities.entrySet()) {
            BigDecimal issued = sumActions(tenantId, workOrder.getId(), entry.getKey(),
                    "ISSUE", List.of("PENDING", "APPLIED"));
            BigDecimal limit = plannedBySku.get(entry.getKey());
            if (issued.add(entry.getValue()).compareTo(limit) > 0) {
                throw new BusinessException(409, "超领拒绝: 组件计划 " + limit.toPlainString()
                        + "，已领/在途 " + issued.toPlainString()
                        + "，本次 " + entry.getValue().toPlainString());
            }
        }
        for (int index = 0; index < request.getLines().size(); index++) {
            ManufacturingExecutionDtos.MaterialLine line = request.getLines().get(index);
            ManufacturingMaterialAction action = prepared.get(index);
            if (action == null) {
                ManufacturingIssuePlan plan = plans.get(line.getComponentSkuCode());
                action = new ManufacturingMaterialAction();
                action.setTenantId(tenantId);
                action.setWorkOrderId(workOrder.getId());
                action.setActionType("ISSUE");
                action.setComponentSkuId(plan.getComponentSkuId());
                action.setComponentSkuCode(plan.getComponentSkuCode());
                action.setComponentSkuName(plan.getComponentSkuName());
                action.setPlannedQty(plan.getPlannedQty());
                action.setActualQty(new BigDecimal(line.getQuantity()));
                action.setBatchNo(line.getBatchNo());
                action.setWarehouseCode(request.getWarehouseCode());
                action.setBusinessDate(parseDate(request.getBusinessDate()));
                action.setStatus("PENDING");
                action.setSourceActionId(materialActionId(request.getActionId(), index));
                setMaterialSource(action, workOrder, request.getSourceDocumentId(), request.getBusinessDate());
                action.setVersion(0);
                action.setDeleted(0);
                action.setCreateBy("manufacturing");
                action.setUpdateBy("manufacturing");
                materialActionMapper.insert(action);
            }
            if (!"APPLIED".equals(action.getStatus())) {
                applyIssue(tenantId, workOrder, action);
            }
        }
        if (!"IN_PROGRESS".equals(workOrder.getStatus())) {
            workOrder.setStatus("IN_PROGRESS");
            workOrderMapper.updateById(workOrder);
        }
        return view(tenantId, requireWorkOrder(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.WorkOrderView returnMaterials(
            Long id, ManufacturingExecutionDtos.ReturnRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        if ("CREATED".equals(workOrder.getStatus())
                || "CANCELLED".equals(workOrder.getStatus())) {
            throw new BusinessException(409, "工单状态不允许退料");
        }
        List<ManufacturingMaterialAction> prepared = new ArrayList<>();
        List<ManufacturingMaterialAction> originals = new ArrayList<>();
        Map<Long, BigDecimal> newQuantities = new LinkedHashMap<>();
        for (int index = 0; index < request.getLines().size(); index++) {
            ManufacturingExecutionDtos.ReturnLine line = request.getLines().get(index);
            ManufacturingMaterialAction original = materialActionMapper.selectOne(
                    new LambdaQueryWrapper<ManufacturingMaterialAction>()
                            .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                            .eq(ManufacturingMaterialAction::getId, line.getMaterialActionId())
                            .eq(ManufacturingMaterialAction::getWorkOrderId, workOrder.getId())
                            .eq(ManufacturingMaterialAction::getActionType, "ISSUE")
                            .last("LIMIT 1"));
            if (original == null || !"APPLIED".equals(original.getStatus())) {
                throw new BusinessException(409, "原领料动作不存在或未生效");
            }
            BigDecimal quantity = materialQuantity(line.getQuantity(), "退料数量");
            String sourceActionId = materialActionId(request.getActionId(), index);
            ManufacturingMaterialAction existing = materialActionMapper.selectOne(
                    new LambdaQueryWrapper<ManufacturingMaterialAction>()
                            .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                            .eq(ManufacturingMaterialAction::getSourceActionId, sourceActionId)
                            .last("LIMIT 1"));
            originals.add(original);
            if (existing != null) {
                requireMaterialReplay(existing, workOrder, "RETURN", request.getWarehouseCode(),
                        original.getComponentSkuCode(), line.getBatchNo(), quantity, original.getSourceActionId());
                prepared.add(existing);
                continue;
            }
            newQuantities.merge(original.getId(), quantity, BigDecimal::add);
            prepared.add(null);
        }
        for (Map.Entry<Long, BigDecimal> entry : newQuantities.entrySet()) {
            ManufacturingMaterialAction original = originals.stream()
                    .filter(item -> item.getId().equals(entry.getKey()))
                    .findFirst().orElseThrow();
            BigDecimal returned = sumReturns(tenantId, original);
            if (returned.add(entry.getValue()).compareTo(original.getActualQty()) > 0) {
                throw new BusinessException(409, "退料数量超过原领料可退上限: "
                        + original.getComponentSkuCode());
            }
        }
        for (int index = 0; index < request.getLines().size(); index++) {
            ManufacturingExecutionDtos.ReturnLine line = request.getLines().get(index);
            ManufacturingMaterialAction action = prepared.get(index);
            if (action == null) {
                ManufacturingMaterialAction original = originals.get(index);
                action = new ManufacturingMaterialAction();
                action.setTenantId(tenantId);
                action.setWorkOrderId(workOrder.getId());
                action.setActionType("RETURN");
                action.setComponentSkuId(original.getComponentSkuId());
                action.setComponentSkuCode(original.getComponentSkuCode());
                action.setComponentSkuName(original.getComponentSkuName());
                action.setActualQty(new BigDecimal(line.getQuantity()));
                action.setBatchNo(line.getBatchNo() == null || line.getBatchNo().isBlank()
                        ? original.getBatchNo() : line.getBatchNo());
                action.setWarehouseCode(request.getWarehouseCode());
                action.setBusinessDate(parseDate(request.getBusinessDate()));
                action.setStatus("PENDING");
                action.setSourceActionId(materialActionId(request.getActionId(), index));
                setMaterialSource(action, workOrder, request.getSourceDocumentId(), request.getBusinessDate());
                action.setOriginalIssueActionId(original.getSourceActionId());
                action.setVersion(0);
                action.setDeleted(0);
                action.setCreateBy("manufacturing");
                action.setUpdateBy("manufacturing");
                materialActionMapper.insert(action);
            }
            if (!"APPLIED".equals(action.getStatus())) {
                applyReturn(tenantId, workOrder, action);
            }
        }
        return view(tenantId, requireWorkOrder(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.MaterialActionView retryMaterial(Long id, Long actionId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        ManufacturingMaterialAction action = materialActionMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getId, actionId)
                        .eq(ManufacturingMaterialAction::getWorkOrderId, workOrder.getId())
                        .last("LIMIT 1"));
        if (action == null) {
            throw new BusinessException(404, "物料动作不存在");
        }
        if ("APPLIED".equals(action.getStatus())) {
            return materialView(action);
        }
        if ("ISSUE".equals(action.getActionType())) {
            applyIssue(tenantId, workOrder, action);
        } else {
            applyReturn(tenantId, workOrder, action);
        }
        return materialView(materialActionMapper.selectById(action.getId()));
    }

    private String materialActionId(String requestId, int index) {
        String key = requestId + ":" + index;
        if (key.length() <= 128) {
            return key;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return "MAT-" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private void requireMaterialReplay(ManufacturingMaterialAction action, ManufacturingWorkOrder workOrder,
                                       String type, String warehouseCode, String skuCode, String batchNo,
                                       BigDecimal quantity, String originalActionId) {
        if (!workOrder.getId().equals(action.getWorkOrderId()) || !type.equals(action.getActionType())
                || !warehouseCode.equals(action.getWarehouseCode()) || !skuCode.equals(action.getComponentSkuCode())
                || action.getActualQty().compareTo(quantity) != 0
                || !Objects.equals(originalActionId, action.getOriginalIssueActionId())
                || batchNo != null && !batchNo.isBlank() && !batchNo.equalsIgnoreCase(action.getBatchNo())) {
            throw new BusinessException(409, "相同工单动作 ID 绑定了不同领退料请求");
        }
    }

    private void setMaterialSource(ManufacturingMaterialAction action, ManufacturingWorkOrder workOrder,
                                   String documentId, String businessDate) {
        action.setSourceDocumentId(documentId == null ? workOrder.getWorkOrderNo() : documentId);
        action.setSourceBusinessDate(businessDate);
    }

    private String materialSourceDocument(ManufacturingWorkOrder workOrder, ManufacturingMaterialAction action) {
        return action.getSourceDocumentId() == null ? workOrder.getWorkOrderNo() : action.getSourceDocumentId();
    }

    private void applyIssue(Long tenantId, ManufacturingWorkOrder workOrder, ManufacturingMaterialAction action) {
        DemandSupplyClients.ProductionIssueBody body =
                new DemandSupplyClients.ProductionIssueBody();
        body.setWarehouseCode(action.getWarehouseCode());
        body.setSkuCode(action.getComponentSkuCode());
        body.setQuantity(action.getActualQty().toPlainString());
        body.setBatchNo(action.getBatchNo());
        body.setSourceActionId(action.getSourceActionId());
        body.setSourceDocumentId(materialSourceDocument(workOrder, action));
        body.setBusinessDate(action.getSourceBusinessDate());
        applyMaterial(tenantId, workOrder, action, () -> inventoryClient.productionIssue(tenantId, tenantId, body));
    }

    private void applyReturn(Long tenantId, ManufacturingWorkOrder workOrder, ManufacturingMaterialAction action) {
        DemandSupplyClients.ProductionReturnBody body =
                new DemandSupplyClients.ProductionReturnBody();
        body.setWarehouseCode(action.getWarehouseCode());
        body.setSkuCode(action.getComponentSkuCode());
        body.setQuantity(action.getActualQty().toPlainString());
        body.setBatchNo(action.getBatchNo());
        body.setOriginalIssueActionId(action.getOriginalIssueActionId());
        body.setSourceActionId(action.getSourceActionId());
        body.setSourceDocumentId(materialSourceDocument(workOrder, action));
        body.setBusinessDate(action.getSourceBusinessDate());
        applyMaterial(tenantId, workOrder, action, () -> inventoryClient.productionReturn(tenantId, tenantId, body));
    }

    private void applyMaterial(Long tenantId, ManufacturingWorkOrder workOrder, ManufacturingMaterialAction action,
                               Supplier<R<DemandSupplyClients.MovementResult>> inventoryOperation) {
        Long actor = requireProductionActor(workOrder);
        try {
            R<DemandSupplyClients.MovementResult> response = inventoryOperation.get();
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new BusinessException(409, response == null || response.getMessage() == null
                        ? "库存服务未返回领退料结果" : response.getMessage());
            }
            applyMaterialResult(action, response.getData());
            action.setAppliedByUserId(actor);
        } catch (FeignException | BusinessException | IllegalStateException exception) {
            action.setStatus("FAILED");
            action.setFailureMessage(truncate(failureMessage(exception)));
            log.warn("工单物料库存调用失败，保留待重试: workOrder={}, actionType={}, sku={}, reason={}",
                    workOrder.getWorkOrderNo(), action.getActionType(), action.getComponentSkuCode(),
                    action.getFailureMessage());
        }
        if (materialActionMapper.updateById(action) != 1) {
            throw new BusinessException(409, "工单物料动作已变更，请按原动作重试");
        }
        if ("APPLIED".equals(action.getStatus())) {
            recordMaterialCollection(tenantId, workOrder, action);
        }
    }

    private void applyMaterialResult(ManufacturingMaterialAction action, DemandSupplyClients.MovementResult result) {
        if (!validId(result.getMovementId())) {
            throw new BusinessException(503, "库存领退料回执缺少移动 ID");
        }
        BigDecimal unitCost = result.getUnitCost() == null ? null : parse(result.getUnitCost(), "领退料单位成本");
        BigDecimal value = result.getValue() == null ? null : parse(result.getValue(), "领退料价值");
        List<MaterialBatchAllocation> parts = result.getBatchAllocations();
        String savedParts = null;
        if (parts != null) {
            checkMaterialAllocations(action, parts, value);
            savedParts = writeTraceJson(parts);
        }
        action.setMovementId(result.getMovementId());
        action.setUnitCost(unitCost);
        action.setValue(value);
        action.setBatchAllocations(savedParts);
        action.setStatus("APPLIED");
        action.setFailureMessage(null);
    }

    private void checkMaterialAllocations(ManufacturingMaterialAction action, List<MaterialBatchAllocation> parts,
                                          BigDecimal value) {
        BigDecimal quantitySum = BigDecimal.ZERO;
        BigDecimal valueSum = BigDecimal.ZERO;
        Set<Long> ids = new HashSet<>();
        for (MaterialBatchAllocation part : parts) {
            if (part == null || !validId(part.allocationId()) || !ids.add(part.allocationId())) {
                throw new BusinessException(503, "库存分摊回执缺少唯一分摊 ID");
            }
            boolean batched = "BATCH".equals(part.kind()) && validId(part.batchId())
                    && part.batchNo() != null && !part.batchNo().isBlank()
                    && part.batchSourceActionId() != null && !part.batchSourceActionId().isBlank();
            boolean unbatched = "UNBATCHED".equals(part.kind()) && part.batchId() == null
                    && part.batchNo() == null && part.batchSourceActionId() == null;
            if (!(batched || unbatched) || action.getBatchNo() != null && !action.getBatchNo().isBlank()
                    && !action.getBatchNo().equalsIgnoreCase(part.batchNo())) {
                throw new BusinessException(503, "库存分摊批次与工单动作不一致");
            }
            quantitySum = quantitySum.add(positive(part.quantity(), "库存分摊数量"));
            BigDecimal partValue = parse(part.value(), "库存分摊价值");
            if (partValue.signum() < 0) {
                throw new BusinessException(503, "库存分摊价值不能为负");
            }
            valueSum = valueSum.add(partValue);
        }
        if (quantitySum.compareTo(action.getActualQty()) != 0 || value == null || valueSum.compareTo(value) != 0) {
            throw new BusinessException(503, "库存分摊总量或总值与回执不一致");
        }
        if ("RETURN".equals(action.getActionType())) {
            checkReturnAllocationSources(action, parts);
        } else if (parts.stream().anyMatch(part -> part.originalIssueAllocationId() != null)) {
            throw new BusinessException(503, "领料分摊回执包含退料引用");
        }
    }

    private void checkReturnAllocationSources(ManufacturingMaterialAction action, List<MaterialBatchAllocation> parts) {
        ManufacturingMaterialAction original = materialActionMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, action.getTenantId())
                        .eq(ManufacturingMaterialAction::getWorkOrderId, action.getWorkOrderId())
                        .eq(ManufacturingMaterialAction::getSourceActionId, action.getOriginalIssueActionId())
                        .eq(ManufacturingMaterialAction::getActionType, "ISSUE")
                        .eq(ManufacturingMaterialAction::getStatus, "APPLIED"));
        if (original == null) {
            throw new BusinessException(409, "无法核对工单退料回执的原领料");
        }
        List<MaterialBatchAllocation> issued = readTraceJson(original.getBatchAllocations(), MATERIAL_ALLOCATIONS);
        if (issued == null) {
            // 过渡期可能只有库存端保存分摊。保留库存的真实回执，历史显式批次仍需匹配。
            if (hasLegacyIssueBatch(original)
                    && parts.stream().anyMatch(part -> !original.getBatchNo().equalsIgnoreCase(part.batchNo()))) {
                throw new BusinessException(503, "退料分摊与历史领料批次不一致");
            }
            return;
        }
        Map<Long, MaterialBatchAllocation> issuedById = issued.stream().collect(
                Collectors.toMap(MaterialBatchAllocation::allocationId, part -> part));
        for (MaterialBatchAllocation part : parts) {
            MaterialBatchAllocation source = issuedById.get(part.originalIssueAllocationId());
            if (source == null || !Objects.equals(source.batchId(), part.batchId())
                    || !Objects.equals(source.batchNo(), part.batchNo()) || !source.kind().equals(part.kind())) {
                throw new BusinessException(503, "退料分摊未关联该工单的原领料批次");
            }
        }
    }

    private BigDecimal materialQuantity(String value, String label) {
        BigDecimal quantity = positive(value, label).stripTrailingZeros();
        if (quantity.scale() > 6 || (long) quantity.precision() - quantity.scale() > 13) {
            throw new BusinessException(400, label + "最多支持 13 位整数和 6 位小数");
        }
        return quantity;
    }

    private boolean validId(Long id) {
        return id != null && id > 0;
    }

    private String writeTraceJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("工单批次追溯记录无法写入", exception);
        }
    }

    private <T> T readTraceJson(String value, TypeReference<T> type) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.readValue(value, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("工单批次追溯记录无法读取", exception);
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.OperationView confirmOperation(
            Long id, Long operationId,
            ManufacturingExecutionDtos.OperationConfirmRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        ManufacturingWoOperation operation = woOperationMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingWoOperation>()
                        .eq(ManufacturingWoOperation::getTenantId, tenantId)
                        .eq(ManufacturingWoOperation::getId, operationId)
                        .eq(ManufacturingWoOperation::getWorkOrderId, workOrder.getId())
                        .last("LIMIT 1"));
        if (operation == null) {
            throw new BusinessException(404, "工单工序不存在");
        }
        if ("CONFIRMED".equals(operation.getStatus())) {
            if (request.getActionId().equals(operation.getConfirmedActionId())) {
                return operationView(operation);
            }
            throw new BusinessException(409, "工序已确认");
        }
        if ("CANCELLED".equals(workOrder.getStatus()) || "COMPLETED".equals(workOrder.getStatus())
                || "CLOSED".equals(workOrder.getStatus())) {
            throw new BusinessException(409, "工单状态不允许工序确认");
        }
        Long actor = requireProductionActor(workOrder);
        LocalDateTime confirmedAt = LocalDateTime.now();
        LocalDate businessDate = request.getBusinessDate() == null ? confirmedAt.toLocalDate() : request.getBusinessDate();
        if (businessDate.isAfter(confirmedAt.toLocalDate())) {
            throw new BusinessException(400, "工序业务日期不能晚于确认日");
        }
        BigDecimal confirmedMinutes = nonNegative(request.getConfirmedMinutes(), "确认工时");
        if (confirmedMinutes.stripTrailingZeros().scale() > 6 || confirmedMinutes.precision() - confirmedMinutes.scale() > 13) {
            throw new BusinessException(400, "确认工时超出支持的精度");
        }
        operation.setStatus("CONFIRMED");
        operation.setConfirmedQty(nonNegative(request.getConfirmedQty(), "确认数量"));
        operation.setConfirmedMinutes(confirmedMinutes.setScale(6, RoundingMode.UNNECESSARY));
        operation.setConfirmedActionId(request.getActionId());
        operation.setConfirmedAt(confirmedAt);
        operation.setConfirmedByUserId(actor);
        if (woOperationMapper.updateById(operation) != 1) {
            throw new BusinessException(409, "工单工序已变更，请按原动作重试");
        }
        operationCostService.record(workOrder, operation, businessDate);
        return operationView(operation);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.QcResultView qc(
            Long id, ManufacturingExecutionDtos.QcRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        ManufacturingQcResult existing = qcResultMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingQcResult>()
                        .eq(ManufacturingQcResult::getTenantId, tenantId)
                        .eq(ManufacturingQcResult::getSourceActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (!workOrder.getId().equals(existing.getWorkOrderId())) {
                throw new BusinessException(409, "质检动作已关联其他工单");
            }
            return qcView(existing);
        }
        requireExecutable(workOrder);
        ServiceRequestIdentity inspector = ServiceIdentityContext.require();
        boolean independent = requiresIndependentQuality(tenantId);
        if (independent) {
            verifyIndependentInspector(workOrder, inspector.userId());
        }
        BigDecimal inspected = positive(request.getInspectedQty(), "送检数量");
        BigDecimal passed = nonNegative(request.getPassedQty(), "合格数量");
        BigDecimal failed = nonNegative(request.getFailedQty(), "不合格数量");
        if (passed.add(failed).compareTo(inspected) != 0) {
            throw new BusinessException(400, "合格数量与不合格数量之和必须等于送检数量");
        }
        BigDecimal completed = sumCompletions(tenantId, workOrder.getId());
        BigDecimal failedBefore = sumQcFailed(tenantId, workOrder.getId());
        if (completed.add(failedBefore).add(inspected)
                .compareTo(workOrder.getQuantity()) > 0) {
            throw new BusinessException(409, "送检数量超过工单剩余数量");
        }
        String disposition = request.getDisposition();
        if (disposition == null || disposition.isBlank()) {
            disposition = failed.signum() > 0 ? "QUARANTINE" : "NONE";
        }
        if (!List.of("NONE", "QUARANTINE", "SCRAP").contains(disposition)) {
            throw new BusinessException(400, "不支持的质检处置方式");
        }
        ManufacturingQcResult result = new ManufacturingQcResult();
        result.setTenantId(tenantId);
        result.setWorkOrderId(workOrder.getId());
        result.setInspectedQty(inspected);
        result.setPassedQty(passed);
        result.setFailedQty(failed);
        result.setDisposition(disposition);
        result.setBatchNo(request.getBatchNo());
        String displayInspector = independent || request.getInspector() == null || request.getInspector().isBlank()
                ? inspector.username() : request.getInspector();
        result.setInspector(displayInspector);
        result.setInspectorUserId(inspector.userId());
        result.setRemark(request.getRemark());
        result.setSourceActionId(request.getActionId());
        result.setVersion(0);
        result.setDeleted(0);
        result.setCreateBy("manufacturing");
        result.setUpdateBy("manufacturing");
        qcResultMapper.insert(result);
        if (independent) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    Metrics.counter(QUALITY_METRIC, "result", "recorded").increment();
                }
            });
        }
        return qcView(result);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.CompletionView complete(
            Long id, ManufacturingExecutionDtos.CompletionRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        ManufacturingCompletion existing = completionMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingCompletion>()
                        .eq(ManufacturingCompletion::getTenantId, tenantId)
                        .eq(ManufacturingCompletion::getSourceActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (!workOrder.getId().equals(existing.getWorkOrderId())) {
                throw new BusinessException(409, "完工动作已关联其他工单");
            }
            return completionView(existing);
        }
        List<ManufacturingCostCollection> operationCosts = costCollectionMapper.selectList(new LambdaQueryWrapper<ManufacturingCostCollection>()
                .eq(ManufacturingCostCollection::getTenantId, tenantId)
                .eq(ManufacturingCostCollection::getWorkOrderId, id)
                .isNotNull(ManufacturingCostCollection::getOperationId));
        boolean approvedAllocation = !operationCosts.isEmpty();
        if (operationCosts.stream().anyMatch(cost -> !"COLLECTED".equals(cost.getStatus()))) {
            throw new BusinessException(409, "工序成本仍有待计或待过账，请先核对工单成本");
        }
        if (approvedAllocation && costAllocationMapper.exists(new LambdaQueryWrapper<ManufacturingCostAllocation>()
                .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                .eq(ManufacturingCostAllocation::getWorkOrderId, id)
                .eq(ManufacturingCostAllocation::getAllocationType, "SCRAP")
                .ne(ManufacturingCostAllocation::getStatus, "POSTED"))) {
            throw new BusinessException(409, "原报废仍待过账，请先按原动作恢复");
        }
        ManufacturingQcResult qc = qcResultMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingQcResult>()
                        .eq(ManufacturingQcResult::getTenantId, tenantId)
                        .eq(ManufacturingQcResult::getId, request.getQcResultId())
                        .eq(ManufacturingQcResult::getWorkOrderId, workOrder.getId())
                        .last("LIMIT 1"));
        if (qc == null) {
            throw new BusinessException(404, "质检结果不存在");
        }
        Long actor = requireProductionActor(workOrder);
        if (requiresIndependentQuality(tenantId) && !validId(qc.getInspectorUserId())) {
            rejectIndependentQuality("actor_unverified", 409, "质检结果缺少可信操作人，请复核原单");
        }
        ManufacturingCompletion completedForQc = completionMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingCompletion>()
                        .eq(ManufacturingCompletion::getTenantId, tenantId)
                        .eq(ManufacturingCompletion::getQcResultId, qc.getId())
                        .last("LIMIT 1"));
        if (completedForQc != null) {
            throw new BusinessException(409, "该质检结果已完成入库");
        }
        if (qc.getPassedQty().signum() <= 0) {
            throw new BusinessException(409, "质检合格数量为零，无法完工入库");
        }
        BigDecimal completedTotal = sumCompletions(tenantId, workOrder.getId());
        if (completedTotal.add(qc.getPassedQty()).compareTo(workOrder.getQuantity()) > 0) {
            throw new BusinessException(409, "完工数量超过工单数量");
        }
        String fgBatchNo = request.getFgBatchNo() == null || request.getFgBatchNo().isBlank()
                ? qc.getBatchNo() : request.getFgBatchNo();
        ensureCostCollections(tenantId, workOrder);
        BigDecimal collected = sumCollectedCost(tenantId, workOrder.getId());
        BigDecimal alreadyOut = sumCompletionValues(tenantId, workOrder.getId())
                .add(sumScrapPosted(tenantId, workOrder.getId()));
        BigDecimal failedBefore = sumQcFailed(tenantId, workOrder.getId())
                .subtract(qc.getFailedQty());
        CostPlan costPlan;
        if (approvedAllocation) {
            BigDecimal remainingQty = workOrder.getQuantity().subtract(completedTotal)
                    .subtract(postedScrapQuantity(tenantId, id));
            costPlan = approvedCostPlan(qc, request.getUnitCost(), collected.subtract(alreadyOut), remainingQty);
        } else {
            costPlan = planCost(workOrder, qc, request.getUnitCost(), collected, alreadyOut, completedTotal, failedBefore);
        }
        LocalDate completionDate = explicitBusinessDate(request.getBusinessDate());
        if (approvedAllocation && (completionDate == null || completionDate.isAfter(LocalDate.now()))) {
            throw new BusinessException(400, "请提供实际完工业务日期");
        }
        List<ManufacturingBatchGenealogy> genealogy = genealogyEntries(
                tenantId, workOrder, completedTotal, qc.getPassedQty(), fgBatchNo);
        DemandSupplyClients.ProductionReceiptBody body =
                new DemandSupplyClients.ProductionReceiptBody();
        body.setWarehouseCode(request.getWarehouseCode());
        body.setSkuCode(workOrder.getProductSkuCode());
        body.setQuantity(qc.getPassedQty().toPlainString());
        body.setUnitCost(costPlan.unitCost.toPlainString());
        if (approvedAllocation) {
            body.setApprovedValue(costPlan.completionAmount.toPlainString());
        }
        body.setBatchNo(fgBatchNo);
        body.setSourceActionId(request.getActionId());
        body.setSourceDocumentId(workOrder.getWorkOrderNo());
        body.setBusinessDate(request.getBusinessDate());
        R<DemandSupplyClients.MovementResult> response =
                inventoryClient.productionReceipt(tenantId, tenantId, body);
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(503, "库存服务未返回成品入库结果");
        }
        DemandSupplyClients.MovementResult result = response.getData();
        if (approvedAllocation && (result.getValue() == null
                || costPlan.completionAmount.compareTo(new BigDecimal(result.getValue())) != 0)) {
            throw new BusinessException(409, "成品入库回执金额与已批准的成本分配不一致");
        }
        if (qc.getFailedQty().signum() > 0 && "QUARANTINE".equals(qc.getDisposition())) {
            quarantineFailed(tenantId, workOrder, qc, request);
        }
        ManufacturingCompletion completion = new ManufacturingCompletion();
        completion.setTenantId(tenantId);
        completion.setWorkOrderId(workOrder.getId());
        completion.setQcResultId(qc.getId());
        completion.setCompletedQty(qc.getPassedQty());
        completion.setCompletedByUserId(actor);
        completion.setFgBatchNo(fgBatchNo);
        completion.setUnitCost(costPlan.unitCost);
        completion.setValue(costPlan.completionAmount);
        completion.setMovementId(result.getMovementId());
        completion.setStatus("RECEIVED");
        completion.setSourceActionId(request.getActionId());
        completion.setBusinessDate(completionDate);
        completion.setVersion(0);
        completion.setDeleted(0);
        completion.setCreateBy("manufacturing");
        completion.setUpdateBy("manufacturing");
        completionMapper.insert(completion);
        for (ManufacturingBatchGenealogy entry : genealogy) {
            entry.setCompletionId(completion.getId());
            genealogyMapper.insert(entry);
        }
        String period = periodOf(request.getBusinessDate());
        saveAllocation(tenantId, workOrder, completion.getId(),
                "ALLOC:" + request.getActionId(), "COMPLETION",
                costPlan.completionAmount, costPlan.residualAfterCompletion, period,
                completionDate, null, "POSTED", null);
        if (qc.getFailedQty().signum() > 0 && "SCRAP".equals(qc.getDisposition())
                && costPlan.scrapAmount.signum() > 0) {
            recordScrapAllocation(tenantId, workOrder, qc, request,
                    costPlan.scrapAmount, costPlan.residualAfterScrap, period,
                    request.getBusinessDate() == null ? LocalDate.now() : completionDate);
        } else if (qc.getFailedQty().signum() > 0 && "SCRAP".equals(qc.getDisposition())) {
            saveAllocation(tenantId, workOrder, null,
                    "SCRAP:" + qc.getSourceActionId(), "SCRAP",
                    BigDecimal.ZERO, costPlan.residualAfterCompletion, period,
                    completionDate, null, "POSTED", null);
        }
        BigDecimal newCompleted = completedTotal.add(qc.getPassedQty());
        if (approvedAllocation) {
            newCompleted = newCompleted.add(postedScrapQuantity(tenantId, id));
        }
        String nextStatus = newCompleted.compareTo(workOrder.getQuantity()) >= 0
                ? "COMPLETED" : "IN_PROGRESS";
        if (!nextStatus.equals(workOrder.getStatus())) {
            workOrder.setStatus(nextStatus);
            workOrderMapper.updateById(workOrder);
        }
        return completionView(completion);
    }

    private CostPlan approvedCostPlan(ManufacturingQcResult qc, String requestedUnitCost,
                                      BigDecimal remainingCost, BigDecimal remainingQuantity) {
        BigDecimal scrapQty = "SCRAP".equals(qc.getDisposition()) ? qc.getFailedQty() : BigDecimal.ZERO;
        BigDecimal accountedQuantity = qc.getPassedQty().add(scrapQty);
        if (remainingCost.signum() < 0 || remainingQuantity.signum() <= 0 || accountedQuantity.compareTo(remainingQuantity) > 0) {
            throw new BusinessException(409, "本次完工或报废超出剩余在制成本或数量");
        }
        CostPlan plan = new CostPlan();
        plan.completionAmount = remainingCost.multiply(qc.getPassedQty()).divide(remainingQuantity, 2, RoundingMode.HALF_UP);
        BigDecimal total = remainingCost.multiply(accountedQuantity).divide(remainingQuantity, 2, RoundingMode.HALF_UP);
        plan.scrapAmount = total.subtract(plan.completionAmount);
        plan.unitCost = plan.completionAmount.divide(qc.getPassedQty(), 6, RoundingMode.HALF_UP);
        if (requestedUnitCost != null && !requestedUnitCost.isBlank()
                && parse(requestedUnitCost, "单位成本").compareTo(plan.unitCost) != 0) {
            throw new BusinessException(409, "单位成本与已批准的在制分配不符");
        }
        plan.residualAfterCompletion = remainingCost.subtract(plan.completionAmount).setScale(2, RoundingMode.HALF_UP);
        plan.residualAfterScrap = remainingCost.subtract(total).setScale(2, RoundingMode.HALF_UP);
        return plan;
    }

    private BigDecimal postedScrapQuantity(Long tenantId, Long workOrderId) {
        Set<String> posted = costAllocationMapper.selectList(new LambdaQueryWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .eq(ManufacturingCostAllocation::getWorkOrderId, workOrderId)
                        .eq(ManufacturingCostAllocation::getAllocationType, "SCRAP")
                        .eq(ManufacturingCostAllocation::getStatus, "POSTED"))
                .stream().map(ManufacturingCostAllocation::getSourceActionId).collect(Collectors.toSet());
        if (posted.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return qcResultMapper.selectList(new LambdaQueryWrapper<ManufacturingQcResult>()
                        .eq(ManufacturingQcResult::getTenantId, tenantId)
                        .eq(ManufacturingQcResult::getWorkOrderId, workOrderId)
                        .eq(ManufacturingQcResult::getDisposition, "SCRAP"))
                .stream().filter(row -> posted.contains("SCRAP:" + row.getSourceActionId()))
                .map(ManufacturingQcResult::getFailedQty).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private CostPlan planCost(ManufacturingWorkOrder workOrder, ManufacturingQcResult qc,
                              String requestedUnitCost, BigDecimal collected,
                              BigDecimal alreadyOut, BigDecimal completedBefore,
                              BigDecimal failedBefore) {
        BigDecimal quantity = workOrder.getQuantity();
        BigDecimal rate = quantity.signum() == 0 ? BigDecimal.ZERO
                : collected.divide(quantity, 6, RoundingMode.HALF_UP);
        BigDecimal completionAmount = qc.getPassedQty().multiply(rate)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal scrapAmount = qc.getFailedQty().multiply(rate)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal unitCostOverride = null;
        if (requestedUnitCost != null && !requestedUnitCost.isBlank()) {
            try {
                unitCostOverride = new BigDecimal(requestedUnitCost);
            } catch (NumberFormatException exception) {
                throw new BusinessException(400, "批准单位成本格式无效");
            }
            if (unitCostOverride.signum() < 0) {
                throw new BusinessException(400, "批准单位成本不能为负");
            }
            completionAmount = qc.getPassedQty().multiply(unitCostOverride)
                    .setScale(2, RoundingMode.HALF_UP);
        }
        boolean finalEvent = completedBefore.add(qc.getPassedQty())
                .add(failedBefore).add(qc.getFailedQty())
                .compareTo(quantity) == 0;
        if (finalEvent) {
            BigDecimal adjustment = collected.subtract(alreadyOut)
                    .subtract(completionAmount).subtract(scrapAmount);
            if (qc.getFailedQty().signum() > 0) {
                scrapAmount = scrapAmount.add(adjustment);
            } else {
                completionAmount = completionAmount.add(adjustment);
            }
        }
        BigDecimal unitCost = unitCostOverride != null ? unitCostOverride
                : (qc.getPassedQty().signum() == 0 ? BigDecimal.ZERO
                        : completionAmount.divide(qc.getPassedQty(), 6, RoundingMode.HALF_UP));
        CostPlan plan = new CostPlan();
        plan.unitCost = unitCost;
        plan.completionAmount = completionAmount;
        plan.scrapAmount = scrapAmount;
        plan.residualAfterCompletion = collected.subtract(alreadyOut).subtract(completionAmount)
                .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        plan.residualAfterScrap = plan.residualAfterCompletion.subtract(scrapAmount)
                .setScale(2, RoundingMode.HALF_UP);
        return plan;
    }

    private void ensureCostCollections(Long tenantId, ManufacturingWorkOrder workOrder) {
        for (ManufacturingMaterialAction action : materialActionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getWorkOrderId, workOrder.getId())
                        .eq(ManufacturingMaterialAction::getStatus, "APPLIED"))) {
            recordMaterialCollection(tenantId, workOrder, action);
        }
        for (ManufacturingWoOperation operation : woOperationMapper.selectList(
                new LambdaQueryWrapper<ManufacturingWoOperation>()
                        .eq(ManufacturingWoOperation::getTenantId, tenantId)
                        .eq(ManufacturingWoOperation::getWorkOrderId, workOrder.getId())
                        .eq(ManufacturingWoOperation::getStatus, "CONFIRMED"))) {
            recoverLegacyOperationCollection(tenantId, workOrder, operation);
        }
    }

    private void recoverLegacyOperationCollection(Long tenantId, ManufacturingWorkOrder workOrder,
                                                  ManufacturingWoOperation operation) {
        String action = "OP:" + Objects.toString(operation.getConfirmedActionId(), operation.getId().toString());
        if (costCollectionMapper.exists(new LambdaQueryWrapper<ManufacturingCostCollection>()
                .eq(ManufacturingCostCollection::getTenantId, tenantId)
                .and(match -> match.eq(ManufacturingCostCollection::getSourceActionId, action)
                        .or().eq(ManufacturingCostCollection::getOperationId, operation.getId())))) {
            return;
        }
        LocalDate date = operation.getConfirmedAt() == null ? LocalDate.now() : operation.getConfirmedAt().toLocalDate();
        ManufacturingWorkCenterRate rate = rateMapper.selectOne(new LambdaQueryWrapper<ManufacturingWorkCenterRate>()
                .eq(ManufacturingWorkCenterRate::getTenantId, tenantId)
                .eq(ManufacturingWorkCenterRate::getWorkCenterId, operation.getWorkCenterId())
                .eq(ManufacturingWorkCenterRate::getStatus, "ACTIVE")
                .le(ManufacturingWorkCenterRate::getEffectiveFrom, date)
                .orderByDesc(ManufacturingWorkCenterRate::getEffectiveFrom)
                .last("LIMIT 1"));
        ManufacturingCostCollection collection = new ManufacturingCostCollection();
        collection.setTenantId(tenantId);
        collection.setWorkOrderId(workOrder.getId());
        collection.setSourceType("OPERATION");
        collection.setSourceActionId(action);
        collection.setAmount(rate == null ? new BigDecimal("0.00") : operation.getConfirmedMinutes()
                .divide(new BigDecimal("60"), 8, RoundingMode.HALF_UP).multiply(rate.getRatePerHour())
                .setScale(2, RoundingMode.HALF_UP));
        collection.setPeriod(periodOf(operation.getConfirmedAt()));
        collection.setStatus(rate == null ? "PENDING_COST" : "COLLECTED");
        collection.setMemo("历史工序 " + operation.getOperationName() + " 工时成本");
        collection.setBusinessDate(date);
        collection.setVersion(0);
        collection.setDeleted(0);
        collection.setCreateBy("manufacturing");
        collection.setUpdateBy("manufacturing");
        costCollectionMapper.insert(collection);
    }

    private void recordMaterialCollection(Long tenantId, ManufacturingWorkOrder workOrder,
                                          ManufacturingMaterialAction action) {
        String sourceActionId = "MAT:" + action.getSourceActionId();
        if (costCollectionMapper.selectCount(new LambdaQueryWrapper<ManufacturingCostCollection>()
                .eq(ManufacturingCostCollection::getTenantId, tenantId)
                .eq(ManufacturingCostCollection::getSourceActionId, sourceActionId)) > 0) {
            return;
        }
        boolean issue = "ISSUE".equals(action.getActionType());
        BigDecimal amount = action.getValue() == null ? BigDecimal.ZERO : action.getValue();
        ManufacturingCostCollection collection = new ManufacturingCostCollection();
        collection.setTenantId(tenantId);
        collection.setWorkOrderId(workOrder.getId());
        collection.setSourceType("MATERIAL");
        collection.setSourceActionId(sourceActionId);
        collection.setAmount(issue ? amount : amount.negate());
        collection.setPeriod(periodOf(action.getBusinessDate()));
        collection.setStatus(action.getValue() == null ? "PENDING_COST" : "COLLECTED");
        collection.setMemo(issue ? "生产领料 " + action.getSourceActionId()
                : "生产退料 " + action.getSourceActionId());
        collection.setBusinessDate(action.getBusinessDate() == null ? null
                : action.getBusinessDate().toLocalDate());
        collection.setVersion(0);
        collection.setDeleted(0);
        collection.setCreateBy("manufacturing");
        collection.setUpdateBy("manufacturing");
        try {
            costCollectionMapper.insert(collection);
        } catch (DuplicateKeyException ignored) {
            // 同一物料动作只归集一次
        }
    }

    private void recordScrapAllocation(Long tenantId, ManufacturingWorkOrder workOrder,
                                       ManufacturingQcResult qc,
                                       ManufacturingExecutionDtos.CompletionRequest request,
                                       BigDecimal amount, BigDecimal residual, String period, LocalDate businessDate) {
        ManufacturingCostAllocation allocation = saveAllocation(tenantId, workOrder, null,
                "SCRAP:" + qc.getSourceActionId(), "SCRAP", amount, residual, period,
                businessDate, null, "PENDING", null);
        postScrap(tenantId, workOrder, qc, request, allocation);
    }

    private ManufacturingCostAllocation saveAllocation(
            Long tenantId, ManufacturingWorkOrder workOrder, Long completionId,
            String sourceActionId, String type, BigDecimal amount, BigDecimal residual,
            String period, LocalDate businessDate, Long voucherId, String status, String failureMessage) {
        ManufacturingCostAllocation existing = costAllocationMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .eq(ManufacturingCostAllocation::getSourceActionId, sourceActionId)
                        .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }
        ManufacturingCostAllocation allocation = new ManufacturingCostAllocation();
        allocation.setTenantId(tenantId);
        allocation.setWorkOrderId(workOrder.getId());
        allocation.setCompletionId(completionId);
        allocation.setSourceActionId(sourceActionId);
        allocation.setAllocationType(type);
        allocation.setAllocatedAmount(amount);
        allocation.setResidualWip(residual);
        allocation.setPeriod(period);
        allocation.setBusinessDate(businessDate);
        allocation.setVoucherId(voucherId);
        allocation.setStatus(status);
        allocation.setFailureMessage(failureMessage);
        allocation.setVersion(0);
        allocation.setDeleted(0);
        allocation.setCreateBy("manufacturing");
        allocation.setUpdateBy("manufacturing");
        try {
            costAllocationMapper.insert(allocation);
        } catch (DuplicateKeyException ignored) {
            return costAllocationMapper.selectOne(
                    new LambdaQueryWrapper<ManufacturingCostAllocation>()
                            .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                            .eq(ManufacturingCostAllocation::getSourceActionId, sourceActionId)
                            .last("LIMIT 1"));
        }
        return allocation;
    }

    private void postScrap(Long tenantId, ManufacturingWorkOrder workOrder,
                           ManufacturingQcResult qc,
                           ManufacturingExecutionDtos.CompletionRequest request,
                           ManufacturingCostAllocation allocation) {
        if (allocation.getAllocatedAmount().signum() == 0) {
            costAllocationMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ManufacturingCostAllocation>()
                            .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                            .eq(ManufacturingCostAllocation::getId, allocation.getId())
                            .set(ManufacturingCostAllocation::getStatus, "POSTED"));
            allocation.setStatus("POSTED");
            return;
        }
        FinancePostingClient.PostingBody body = new FinancePostingClient.PostingBody();
        body.setLedgerCode(ledgerCode);
        body.setLegalEntityCode(workOrder.getLegalEntityCode());
        body.setSourceDomain("MANUFACTURING");
        body.setSourceActionId(allocation.getSourceActionId());
        body.setPostingType("PROD_SCRAP");
        if (allocation.getBusinessDate() != null) {
            body.setBusinessDate(allocation.getBusinessDate().toString());
        } else {
            body.setBusinessDate(request.getBusinessDate() == null
                    ? LocalDate.now().toString()
                    : request.getBusinessDate().substring(0, 10));
        }
        body.setCurrencyCode(currencyCode);
        body.setMemo("生产报废 " + workOrder.getWorkOrderNo());
        FinancePostingClient.PostingLine debit = new FinancePostingClient.PostingLine();
        debit.setAccountCode("6711");
        debit.setDebit(allocation.getAllocatedAmount());
        debit.setSourceDocumentId(workOrder.getWorkOrderNo());
        FinancePostingClient.PostingLine credit = new FinancePostingClient.PostingLine();
        credit.setAccountCode("5001");
        credit.setCredit(allocation.getAllocatedAmount());
        credit.setSourceDocumentId(workOrder.getWorkOrderNo());
        body.setLines(List.of(debit, credit));
        String status;
        Long voucherId = null;
        String failure = null;
        try {
            R<FinancePostingClient.VoucherResult> response =
                    financePostingClient.post(tenantId, tenantId, body);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new IllegalStateException("财务未返回报废凭证");
            }
            voucherId = response.getData().getId();
            status = "POSTED";
        } catch (FeignException | BusinessException | IllegalStateException exception) {
            status = "PENDING";
            failure = truncate(failureMessage(exception));
            log.warn("报废过账失败，保留待重试: workOrder={}, qc={}, reason={}",
                    workOrder.getWorkOrderNo(), qc.getSourceActionId(), failure);
        }
        costAllocationMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .eq(ManufacturingCostAllocation::getId, allocation.getId())
                        .set(ManufacturingCostAllocation::getStatus, status)
                        .set(ManufacturingCostAllocation::getVoucherId, voucherId)
                        .set(ManufacturingCostAllocation::getFailureMessage, failure)
                        .setSql("version = version + 1"));
        allocation.setStatus(status);
        allocation.setVoucherId(voucherId);
        allocation.setFailureMessage(failure);
    }

    private BigDecimal sumCollectedCost(Long tenantId, Long workOrderId) {
        return costCollectionMapper.selectList(new LambdaQueryWrapper<ManufacturingCostCollection>()
                        .eq(ManufacturingCostCollection::getTenantId, tenantId)
                        .eq(ManufacturingCostCollection::getWorkOrderId, workOrderId)
                        .eq(ManufacturingCostCollection::getStatus, "COLLECTED"))
                .stream().map(ManufacturingCostCollection::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumCompletionValues(Long tenantId, Long workOrderId) {
        return completionMapper.selectList(new LambdaQueryWrapper<ManufacturingCompletion>()
                        .eq(ManufacturingCompletion::getTenantId, tenantId)
                        .eq(ManufacturingCompletion::getWorkOrderId, workOrderId))
                .stream().map(ManufacturingCompletion::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumScrapPosted(Long tenantId, Long workOrderId) {
        return costAllocationMapper.selectList(
                        new LambdaQueryWrapper<ManufacturingCostAllocation>()
                                .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                                .eq(ManufacturingCostAllocation::getWorkOrderId, workOrderId)
                                .eq(ManufacturingCostAllocation::getAllocationType, "SCRAP")
                                .eq(ManufacturingCostAllocation::getStatus, "POSTED"))
                .stream().map(ManufacturingCostAllocation::getAllocatedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String periodOf(String businessDate) {
        if (businessDate != null && businessDate.length() >= 7) {
            return businessDate.substring(0, 7);
        }
        return LocalDate.now().toString().substring(0, 7);
    }

    private LocalDate explicitBusinessDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return value.length() == 10
                    ? LocalDate.parse(value)
                    : LocalDateTime.parse(value.replace(' ', 'T')).toLocalDate();
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private String periodOf(LocalDateTime time) {
        return (time == null ? LocalDateTime.now() : time).toString().substring(0, 7);
    }

    private static class CostPlan {
        private BigDecimal unitCost;
        private BigDecimal completionAmount;
        private BigDecimal scrapAmount;
        private BigDecimal residualAfterCompletion;
        private BigDecimal residualAfterScrap;
    }

    private void quarantineFailed(Long tenantId, ManufacturingWorkOrder workOrder,
                                  ManufacturingQcResult qc,
                                  ManufacturingExecutionDtos.CompletionRequest request) {
        DemandSupplyClients.QuarantineBatchBody body =
                new DemandSupplyClients.QuarantineBatchBody();
        body.setWarehouseCode(request.getWarehouseCode());
        body.setSkuCode(workOrder.getProductSkuCode());
        body.setBatchNo(qc.getBatchNo() + "-Q");
        body.setQuantity(qc.getFailedQty().toPlainString());
        body.setUnitCost("0");
        body.setQualityStatus("QUARANTINED");
        body.setSourceActionId(request.getActionId() + ":Q");
        body.setSourceDocumentId(workOrder.getWorkOrderNo());
        body.setBusinessDate(request.getBusinessDate());
        R<DemandSupplyClients.BatchResult> response =
                inventoryClient.receiveQuarantineBatch(tenantId, tenantId, body);
        if (response == null || response.getCode() != 200) {
            throw new BusinessException(503, "库存服务未返回隔离批次结果");
        }
    }

    private List<ManufacturingBatchGenealogy> genealogyEntries(
            Long tenantId, ManufacturingWorkOrder workOrder, BigDecimal completedBefore,
            BigDecimal completedQty, String fgBatchNo) {
        Map<GenealogySource, BigDecimal> previouslyConsumed = previouslyAssignedBatches(tenantId, workOrder, completedBefore);
        BigDecimal remainingWorkOrderQty = workOrder.getQuantity().subtract(completedBefore);
        List<ManufacturingMaterialAction> actions = materialActionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getWorkOrderId, workOrder.getId())
                        .eq(ManufacturingMaterialAction::getStatus, "APPLIED")
                        .orderByAsc(ManufacturingMaterialAction::getId));
        Map<String, List<ManufacturingMaterialAction>> returnsByIssue = actions.stream()
                .filter(action -> "RETURN".equals(action.getActionType()) && action.getOriginalIssueActionId() != null)
                .collect(Collectors.groupingBy(ManufacturingMaterialAction::getOriginalIssueActionId));
        List<ManufacturingBatchGenealogy> entries = new ArrayList<>();
        for (ManufacturingMaterialAction action : actions) {
            if (!"ISSUE".equals(action.getActionType())) {
                continue;
            }
            List<MaterialBatchAllocation> issued = readTraceJson(action.getBatchAllocations(), MATERIAL_ALLOCATIONS);
            if (issued == null) {
                if (!hasLegacyIssueBatch(action)) {
                    continue;
                }
                issued = List.of(new MaterialBatchAllocation(null, "BATCH", null, action.getBatchNo(), null,
                        action.getActualQty().toPlainString(), null, null));
            }
            List<ManufacturingMaterialAction> returns = returnsByIssue.getOrDefault(action.getSourceActionId(), List.of());
            if (returns.stream().anyMatch(item -> item.getBatchAllocations() == null)) {
                // 旧退料无实际批次分摊时，从物料动作查追溯缺口，无法算出批次净耗用。
                continue;
            }
            for (MaterialBatchAllocation issuePart : issued) {
                if (!"BATCH".equals(issuePart.kind())) {
                    continue;
                }
                List<BatchReturnSource> appliedReturns = returnedFromAllocation(issuePart, returns);
                BigDecimal issuedQty = new BigDecimal(issuePart.quantity());
                BigDecimal returnedQty = appliedReturns.stream().map(item -> new BigDecimal(item.quantity()))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal netQty = issuedQty.subtract(returnedQty);
                if (netQty.signum() < 0) {
                    throw new BusinessException(409, "原领料批次的实际退料超过分摊数量");
                }
                GenealogySource source = new GenealogySource(issuePart.allocationId(), action.getMovementId(), issuePart.batchNo());
                BigDecimal alreadyAssigned = previouslyConsumed.getOrDefault(source, BigDecimal.ZERO);
                BigDecimal remainingNetQty = netQty.subtract(alreadyAssigned).max(BigDecimal.ZERO);
                ManufacturingBatchGenealogy entry = new ManufacturingBatchGenealogy();
                entry.setTenantId(tenantId);
                entry.setWorkOrderId(workOrder.getId());
                entry.setFgBatchNo(fgBatchNo);
                entry.setComponentSkuCode(action.getComponentSkuCode());
                entry.setComponentBatchNo(issuePart.batchNo());
                entry.setComponentBatchId(issuePart.batchId());
                entry.setIssueMovementId(action.getMovementId());
                entry.setIssueAllocationId(issuePart.allocationId());
                entry.setIssuedQty(issuedQty);
                entry.setConsumedQty(remainingNetQty.multiply(completedQty)
                        .divide(remainingWorkOrderQty, 6, RoundingMode.HALF_UP));
                entry.setReturnSources(writeTraceJson(appliedReturns));
                entry.setVersion(0);
                entry.setDeleted(0);
                entry.setCreateBy("manufacturing");
                entry.setUpdateBy("manufacturing");
                entries.add(entry);
            }
        }
        return entries;
    }

    private Map<GenealogySource, BigDecimal> previouslyAssignedBatches(
            Long tenantId, ManufacturingWorkOrder workOrder, BigDecimal completedBefore) {
        if (completedBefore.signum() == 0) {
            return Map.of();
        }
        return genealogyMapper.selectList(new LambdaQueryWrapper<ManufacturingBatchGenealogy>()
                        .eq(ManufacturingBatchGenealogy::getTenantId, tenantId)
                        .eq(ManufacturingBatchGenealogy::getWorkOrderId, workOrder.getId()))
                .stream().collect(Collectors.toMap(row -> new GenealogySource(
                                row.getIssueAllocationId(), row.getIssueMovementId(), row.getComponentBatchNo()),
                        ManufacturingBatchGenealogy::getConsumedQty, BigDecimal::add));
    }

    private record GenealogySource(Long allocationId, Long movementId, String batchNo) {}

    private List<BatchReturnSource> returnedFromAllocation(
            MaterialBatchAllocation original, List<ManufacturingMaterialAction> returns) {
        List<BatchReturnSource> sources = new ArrayList<>();
        for (ManufacturingMaterialAction action : returns) {
            for (MaterialBatchAllocation part : readTraceJson(action.getBatchAllocations(), MATERIAL_ALLOCATIONS)) {
                boolean matches = original.allocationId() == null
                        ? original.batchNo().equalsIgnoreCase(part.batchNo())
                        : original.allocationId().equals(part.originalIssueAllocationId())
                                && Objects.equals(original.batchId(), part.batchId());
                if (matches) {
                    sources.add(new BatchReturnSource(action.getSourceActionId(), action.getMovementId(),
                            part.allocationId(), part.quantity()));
                }
            }
        }
        return sources;
    }

    private boolean hasLegacyIssueBatch(ManufacturingMaterialAction action) {
        return "ISSUE".equals(action.getActionType()) && validId(action.getMovementId())
                && action.getBatchNo() != null && !action.getBatchNo().isBlank();
    }

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingExecutionDtos.GenealogyView> genealogy(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = requireWorkOrder(tenantId, id);
        return genealogyMapper.selectList(new LambdaQueryWrapper<ManufacturingBatchGenealogy>()
                        .eq(ManufacturingBatchGenealogy::getTenantId, tenantId)
                        .eq(ManufacturingBatchGenealogy::getWorkOrderId, workOrder.getId())
                        .orderByAsc(ManufacturingBatchGenealogy::getId))
                .stream().map(this::genealogyView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingExecutionDtos.MaterialActionView> pendingMaterials() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return materialActionMapper.selectList(new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .in(ManufacturingMaterialAction::getStatus, List.of("PENDING", "FAILED"))
                        .orderByDesc(ManufacturingMaterialAction::getId))
                .stream().map(this::materialView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingExecutionDtos.WipSummaryView wipSummary(Long tenantId, String period) {
        if (period == null || !period.matches("\\d{4}-\\d{2}")) {
            throw new BusinessException(400, "期间格式必须为 yyyy-MM");
        }
        LocalDateTime start = LocalDate.parse(period + "-01").atStartOfDay();
        LocalDateTime end = start.plusMonths(1);
        List<ManufacturingMaterialAction> actions =
                materialActionMapper.selectList(new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getStatus, "APPLIED")
                        .ge(ManufacturingMaterialAction::getCreateTime, start)
                        .lt(ManufacturingMaterialAction::getCreateTime, end));
        Map<Long, BigDecimal> materialAmounts = new LinkedHashMap<>();
        for (ManufacturingMaterialAction action : actions) {
            if (action.getValue() == null) {
                continue;
            }
            BigDecimal signed = "RETURN".equals(action.getActionType())
                    ? action.getValue().negate() : action.getValue();
            materialAmounts.merge(action.getWorkOrderId(), signed, BigDecimal::add);
        }
        Map<Long, BigDecimal> collectedAmounts = new LinkedHashMap<>();
        java.util.Set<String> collectedSources = new java.util.LinkedHashSet<>();
        for (ManufacturingCostCollection collection : costCollectionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCostCollection>()
                        .eq(ManufacturingCostCollection::getTenantId, tenantId)
                        .eq(ManufacturingCostCollection::getStatus, "COLLECTED")
                        .le(ManufacturingCostCollection::getPeriod, period))) {
            collectedAmounts.merge(collection.getWorkOrderId(), collection.getAmount(),
                    BigDecimal::add);
            collectedSources.add(collection.getSourceActionId());
        }
        for (ManufacturingMaterialAction action : materialActionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getStatus, "APPLIED")
                        .lt(ManufacturingMaterialAction::getCreateTime, end))) {
            String key = "MAT:" + action.getSourceActionId();
            if (action.getValue() == null || collectedSources.contains(key)) {
                continue;
            }
            BigDecimal signed = "RETURN".equals(action.getActionType())
                    ? action.getValue().negate() : action.getValue();
            collectedAmounts.merge(action.getWorkOrderId(), signed, BigDecimal::add);
            collectedSources.add(key);
        }
        long pendingCostCount = costCollectionMapper.selectCount(
                new LambdaQueryWrapper<ManufacturingCostCollection>()
                        .eq(ManufacturingCostCollection::getTenantId, tenantId)
                        .eq(ManufacturingCostCollection::getStatus, "PENDING_COST")
                        .le(ManufacturingCostCollection::getPeriod, period));
        Map<Long, BigDecimal> allocatedAmounts = new LinkedHashMap<>();
        for (ManufacturingCompletion completion : completionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCompletion>()
                        .eq(ManufacturingCompletion::getTenantId, tenantId)
                        .lt(ManufacturingCompletion::getCreateTime, end))) {
            allocatedAmounts.merge(completion.getWorkOrderId(), completion.getValue(),
                    BigDecimal::add);
        }
        for (ManufacturingCostAllocation allocation : costAllocationMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .eq(ManufacturingCostAllocation::getAllocationType, "SCRAP")
                        .eq(ManufacturingCostAllocation::getStatus, "POSTED")
                        .le(ManufacturingCostAllocation::getPeriod, period))) {
            allocatedAmounts.merge(allocation.getWorkOrderId(), allocation.getAllocatedAmount(),
                    BigDecimal::add);
        }
        java.util.Set<Long> workOrderIds = new java.util.LinkedHashSet<>();
        workOrderIds.addAll(materialAmounts.keySet());
        workOrderIds.addAll(collectedAmounts.keySet());
        workOrderIds.addAll(allocatedAmounts.keySet());
        ManufacturingExecutionDtos.WipSummaryView view =
                new ManufacturingExecutionDtos.WipSummaryView();
        view.setPeriod(period);
        view.setScope("TENANT_LEGACY");
        view.setTenantId(tenantId);
        view.setAsOfDate(end.toLocalDate().minusDays(1).toString());
        view.setGeneratedAt(LocalDateTime.now().format(DATE_TIME));
        view.setPendingCostCount((int) pendingCostCount);
        List<ManufacturingExecutionDtos.WipLine> lines = new ArrayList<>();
        BigDecimal totalMaterial = BigDecimal.ZERO;
        BigDecimal totalCollected = BigDecimal.ZERO;
        BigDecimal totalAllocated = BigDecimal.ZERO;
        BigDecimal totalEnding = BigDecimal.ZERO;
        for (Long workOrderId : workOrderIds) {
            ManufacturingWorkOrder workOrder = workOrderMapper.selectOne(new LambdaQueryWrapper<ManufacturingWorkOrder>()
                    .eq(ManufacturingWorkOrder::getTenantId, tenantId)
                    .eq(ManufacturingWorkOrder::getId, workOrderId));
            if (workOrder == null) {
                continue;
            }
            BigDecimal material = materialAmounts.getOrDefault(workOrderId, BigDecimal.ZERO);
            BigDecimal collected = collectedAmounts.getOrDefault(workOrderId, BigDecimal.ZERO);
            BigDecimal allocated = allocatedAmounts.getOrDefault(workOrderId, BigDecimal.ZERO);
            ManufacturingExecutionDtos.WipLine line = new ManufacturingExecutionDtos.WipLine();
            line.setWorkOrderId(workOrder.getId());
            line.setWorkOrderNo(workOrder.getWorkOrderNo());
            line.setStatus(workOrder.getStatus());
            line.setIssuedMaterialCost(material.toPlainString());
            line.setCollectedCost(collected.toPlainString());
            line.setAllocatedCost(allocated.toPlainString());
            line.setEndingWip(collected.subtract(allocated).toPlainString());
            lines.add(line);
            totalMaterial = totalMaterial.add(material);
            totalCollected = totalCollected.add(collected);
            totalAllocated = totalAllocated.add(allocated);
            totalEnding = totalEnding.add(collected.subtract(allocated));
        }
        view.setLines(lines);
        view.setTotalMaterialCost(totalMaterial.toPlainString());
        view.setTotalCollectedCost(totalCollected.toPlainString());
        view.setTotalAllocatedCost(totalAllocated.toPlainString());
        view.setTotalEndingWip(totalEnding.toPlainString());
        return view;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.RateView saveRate(
            ManufacturingExecutionDtos.RateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (!workCenterMapper.exists(new LambdaQueryWrapper<ManufacturingWorkCenter>()
                .eq(ManufacturingWorkCenter::getTenantId, tenantId)
                .eq(ManufacturingWorkCenter::getId, request.getWorkCenterId()))) {
            throw new BusinessException(404, "工作中心不存在");
        }
        BigDecimal rate;
        try {
            rate = new BigDecimal(request.getRatePerHour()).setScale(6, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new BusinessException(400, "费率格式或小数位数无效");
        }
        if (rate.signum() < 0 || rate.precision() > 19) {
            throw new BusinessException(400, "费率超出取值范围");
        }
        LocalDate effectiveFrom;
        try {
            effectiveFrom = LocalDate.parse(request.getEffectiveFrom());
        } catch (Exception exception) {
            throw new BusinessException(400, "生效日期格式无效");
        }
        ManufacturingWorkCenterRate existing = rateMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingWorkCenterRate>()
                        .eq(ManufacturingWorkCenterRate::getTenantId, tenantId)
                        .eq(ManufacturingWorkCenterRate::getWorkCenterId,
                                request.getWorkCenterId())
                        .eq(ManufacturingWorkCenterRate::getEffectiveFrom, effectiveFrom)
                        .last("FOR UPDATE"));
        String approvalRef = request.getApprovalRef() == null ? null : request.getApprovalRef().strip();
        if (approvalRef != null && approvalRef.isEmpty()) {
            throw new BusinessException(400, "费率批准依据不能为空");
        }
        if (existing != null && existing.getApprovalRef() != null) {
            if (existing.getRatePerHour().compareTo(rate) == 0
                    && existing.getApprovalRef().equals(approvalRef) && existing.getApprovedBy().equals(request.getApprovedBy())) {
                return rateView(existing);
            }
            throw new BusinessException(409, "已登记的批准费率按新生效日发布新版本");
        }
        if (existing == null) {
            existing = new ManufacturingWorkCenterRate();
            existing.setTenantId(tenantId);
            existing.setWorkCenterId(request.getWorkCenterId());
            existing.setEffectiveFrom(effectiveFrom);
            existing.setVersion(0);
            existing.setDeleted(0);
            existing.setCreateBy("manufacturing");
        }
        existing.setRatePerHour(rate);
        existing.setApprovedBy(request.getApprovedBy());
        existing.setApprovalRef(approvalRef);
        existing.setRegisteredByUserId(ServiceIdentityContext.require().userId());
        existing.setStatus("ACTIVE");
        existing.setUpdateBy("manufacturing");
        if (existing.getId() == null) {
            try {
                rateMapper.insert(existing);
            } catch (DuplicateKeyException exception) {
                throw new BusinessException(409, "同一工作中心的费率已登记，请核对后重试");
            }
        } else if (rateMapper.updateById(existing) != 1) {
            throw new BusinessException(409, "费率已变更，请核对后重试");
        }
        return rateView(existing);
    }

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingExecutionDtos.RateView> rates(Long workCenterId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<ManufacturingWorkCenterRate> wrapper =
                new LambdaQueryWrapper<ManufacturingWorkCenterRate>()
                        .eq(ManufacturingWorkCenterRate::getTenantId, tenantId)
                        .orderByDesc(ManufacturingWorkCenterRate::getEffectiveFrom);
        if (workCenterId != null) {
            wrapper.eq(ManufacturingWorkCenterRate::getWorkCenterId, workCenterId);
        }
        return rateMapper.selectList(wrapper).stream().map(this::rateView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingExecutionDtos.CostTraceView costTrace(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = requireWorkOrder(tenantId, id);
        List<ManufacturingCostCollection> collections = costCollectionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCostCollection>()
                        .eq(ManufacturingCostCollection::getTenantId, tenantId)
                        .eq(ManufacturingCostCollection::getWorkOrderId, workOrder.getId())
                        .orderByAsc(ManufacturingCostCollection::getId));
        List<ManufacturingCostAllocation> allocations = costAllocationMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .eq(ManufacturingCostAllocation::getWorkOrderId, workOrder.getId())
                        .orderByAsc(ManufacturingCostAllocation::getId));
        BigDecimal collected = BigDecimal.ZERO;
        for (ManufacturingCostCollection collection : collections) {
            if ("COLLECTED".equals(collection.getStatus())) {
                collected = collected.add(collection.getAmount());
            }
        }
        BigDecimal completionCost = sumCompletionValues(tenantId, workOrder.getId());
        BigDecimal scrapCost = sumScrapPosted(tenantId, workOrder.getId());
        ManufacturingExecutionDtos.CostTraceView view =
                new ManufacturingExecutionDtos.CostTraceView();
        view.setWorkOrderId(workOrder.getId());
        view.setWorkOrderNo(workOrder.getWorkOrderNo());
        view.setPeriod(LocalDate.now().toString().substring(0, 7));
        view.setCollectedCost(collected.toPlainString());
        view.setAllocatedCost(completionCost.toPlainString());
        view.setScrapCost(scrapCost.toPlainString());
        view.setEndingWip(collected.subtract(completionCost).subtract(scrapCost)
                .toPlainString());
        view.setCollections(collections.stream().map(this::collectionView).toList());
        view.setAllocations(allocations.stream().map(this::allocationView).toList());
        return view;
    }

    /** {@inheritDoc} */
    @Override
    public ManufacturingExecutionDtos.CostCollectionView retryOperationCost(Long id, Long collectionId) {
        ManufacturingWorkOrder order = requireWorkOrder(ServiceIdentityContext.requireTenantId(), id);
        requireProductionActor(order);
        return collectionView(operationCostService.retry(order, collectionId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingExecutionDtos.CostAllocationView retryAllocation(
            Long id, Long allocationId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingWorkOrder workOrder = lockWorkOrder(tenantId, id);
        requireProductionActor(workOrder);
        ManufacturingCostAllocation allocation = costAllocationMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .eq(ManufacturingCostAllocation::getId, allocationId)
                        .eq(ManufacturingCostAllocation::getWorkOrderId, workOrder.getId())
                        .last("LIMIT 1"));
        if (allocation == null) {
            throw new BusinessException(404, "成本分配不存在");
        }
        if ("POSTED".equals(allocation.getStatus())
                || !"SCRAP".equals(allocation.getAllocationType())) {
            return allocationView(allocation);
        }
        ManufacturingQcResult qc = qcResultMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingQcResult>()
                        .eq(ManufacturingQcResult::getTenantId, tenantId)
                        .eq(ManufacturingQcResult::getWorkOrderId, workOrder.getId())
                        .eq(ManufacturingQcResult::getSourceActionId,
                                allocation.getSourceActionId().substring("SCRAP:".length()))
                        .last("LIMIT 1"));
        if (qc == null) {
            throw new BusinessException(404, "报废来源质检结果不存在");
        }
        ManufacturingExecutionDtos.CompletionRequest retry =
                new ManufacturingExecutionDtos.CompletionRequest();
        retry.setBusinessDate(allocation.getPeriod() + "-01");
        postScrap(tenantId, workOrder, qc, retry, allocation);
        if ("POSTED".equals(allocation.getStatus()) && "IN_PROGRESS".equals(workOrder.getStatus())
                && costCollectionMapper.exists(new LambdaQueryWrapper<ManufacturingCostCollection>()
                .eq(ManufacturingCostCollection::getTenantId, tenantId)
                .eq(ManufacturingCostCollection::getWorkOrderId, id)
                .isNotNull(ManufacturingCostCollection::getOperationId))
                && sumCompletions(tenantId, id).add(postedScrapQuantity(tenantId, id)).compareTo(workOrder.getQuantity()) >= 0) {
            workOrder.setStatus("COMPLETED");
            workOrderMapper.updateById(workOrder);
        }
        return allocationView(costAllocationMapper.selectById(allocation.getId()));
    }

    private ManufacturingExecutionDtos.RateView rateView(ManufacturingWorkCenterRate rate) {
        ManufacturingExecutionDtos.RateView view = new ManufacturingExecutionDtos.RateView();
        view.setId(rate.getId());
        view.setWorkCenterId(rate.getWorkCenterId());
        view.setRatePerHour(rate.getRatePerHour().toPlainString());
        view.setEffectiveFrom(rate.getEffectiveFrom().toString());
        view.setApprovedBy(rate.getApprovedBy());
        view.setApprovalRef(rate.getApprovalRef());
        view.setRegisteredByUserId(rate.getRegisteredByUserId());
        view.setStatus(rate.getStatus());
        return view;
    }

    private ManufacturingExecutionDtos.CostCollectionView collectionView(
            ManufacturingCostCollection collection) {
        ManufacturingExecutionDtos.CostCollectionView view =
                new ManufacturingExecutionDtos.CostCollectionView();
        view.setId(collection.getId());
        view.setSourceType(collection.getSourceType());
        view.setSourceActionId(collection.getSourceActionId());
        view.setAmount(collection.getAmount().toPlainString());
        view.setPeriod(collection.getPeriod());
        view.setStatus(collection.getStatus());
        view.setMemo(collection.getMemo());
        view.setOperationId(collection.getOperationId());
        view.setOperationMinutes(collection.getOperationMinutes() == null ? null : collection.getOperationMinutes().toPlainString());
        view.setRateId(collection.getRateId());
        view.setRatePerHour(collection.getRatePerHour() == null ? null : collection.getRatePerHour().toPlainString());
        view.setRateApprovalRef(collection.getRateApprovalRef());
        view.setVoucherId(collection.getVoucherId());
        view.setPostingRuleVersion(collection.getPostingRuleVersion());
        view.setPostingFailure(collection.getPostingFailure());
        return view;
    }

    private ManufacturingExecutionDtos.CostAllocationView allocationView(
            ManufacturingCostAllocation allocation) {
        ManufacturingExecutionDtos.CostAllocationView view =
                new ManufacturingExecutionDtos.CostAllocationView();
        view.setId(allocation.getId());
        view.setCompletionId(allocation.getCompletionId());
        view.setSourceActionId(allocation.getSourceActionId());
        view.setAllocationType(allocation.getAllocationType());
        view.setAllocatedAmount(allocation.getAllocatedAmount().toPlainString());
        view.setResidualWip(allocation.getResidualWip().toPlainString());
        view.setPeriod(allocation.getPeriod());
        view.setVoucherId(allocation.getVoucherId());
        view.setStatus(allocation.getStatus());
        view.setFailureMessage(allocation.getFailureMessage());
        return view;
    }

    private ManufacturingWorkOrder requireWorkOrder(Long tenantId, Long id) {
        ManufacturingWorkOrder workOrder = workOrderMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingWorkOrder>()
                        .eq(ManufacturingWorkOrder::getTenantId, tenantId)
                        .eq(ManufacturingWorkOrder::getId, id)
                        .last("LIMIT 1"));
        if (workOrder == null) {
            throw new BusinessException(404, "工单不存在");
        }
        return workOrder;
    }

    private ManufacturingWorkOrder lockWorkOrder(Long tenantId, Long id) {
        ManufacturingWorkOrder workOrder = workOrderMapper.selectForUpdate(tenantId, id);
        if (workOrder == null) {
            throw new BusinessException(404, "工单不存在");
        }
        return workOrder;
    }

    private void requireExecutable(ManufacturingWorkOrder workOrder) {
        if (!"RELEASED".equals(workOrder.getStatus())
                && !"IN_PROGRESS".equals(workOrder.getStatus())) {
            throw new BusinessException(409, "工单未下达或状态不允许执行");
        }
    }

    private boolean requiresIndependentQuality(Long tenantId) {
        return tenantId == independentQualityTenantId;
    }

    private Long requireProductionActor(ManufacturingWorkOrder workOrder) {
        Long actor = ServiceIdentityContext.require().userId();
        if (requiresIndependentQuality(workOrder.getTenantId())) {
            if (!validId(actor)) {
                rejectIndependentQuality("actor_unverified", 409, "工单操作缺少可信认证人");
            }
            boolean inspected = qcResultMapper.exists(new LambdaQueryWrapper<ManufacturingQcResult>()
                    .eq(ManufacturingQcResult::getTenantId, workOrder.getTenantId())
                    .eq(ManufacturingQcResult::getWorkOrderId, workOrder.getId())
                    .eq(ManufacturingQcResult::getInspectorUserId, actor));
            if (inspected) {
                rejectIndependentQuality("same_actor", 403, "质检人不能执行同一工单的生产动作");
            }
        }
        return actor;
    }

    private void verifyIndependentInspector(ManufacturingWorkOrder workOrder, Long inspectorId) {
        Long tenant = workOrder.getTenantId();
        Long order = workOrder.getId();
        List<Long> operators = new ArrayList<>();
        woOperationMapper.selectList(new LambdaQueryWrapper<ManufacturingWoOperation>()
                .eq(ManufacturingWoOperation::getTenantId, tenant)
                .eq(ManufacturingWoOperation::getWorkOrderId, order)
                .eq(ManufacturingWoOperation::getStatus, "CONFIRMED"))
                .forEach(operation -> operators.add(operation.getConfirmedByUserId()));
        materialActionMapper.selectList(new LambdaQueryWrapper<ManufacturingMaterialAction>()
                .eq(ManufacturingMaterialAction::getTenantId, tenant)
                .eq(ManufacturingMaterialAction::getWorkOrderId, order)
                .eq(ManufacturingMaterialAction::getStatus, "APPLIED"))
                .forEach(action -> operators.add(action.getAppliedByUserId()));
        completionMapper.selectList(new LambdaQueryWrapper<ManufacturingCompletion>()
                .eq(ManufacturingCompletion::getTenantId, tenant)
                .eq(ManufacturingCompletion::getWorkOrderId, order))
                .forEach(completion -> operators.add(completion.getCompletedByUserId()));
        if (!validId(inspectorId) || operators.isEmpty() || operators.stream().anyMatch(operator -> !validId(operator))) {
            rejectIndependentQuality("actor_unverified", 409, "工单缺少可核实的生产操作人，请先复核");
        }
        if (operators.contains(inspectorId)) {
            rejectIndependentQuality("same_actor", 403, "生产操作人不能登记同一工单的质检结果");
        }
    }

    private void rejectIndependentQuality(String result, int code, String reason) {
        Metrics.counter(QUALITY_METRIC, "result", result).increment();
        log.warn("独立制造质检拒绝，result={}", result);
        throw new BusinessException(code, reason);
    }

    private BigDecimal sumActions(Long tenantId, Long workOrderId, Long componentSkuId,
                                  String actionType, List<String> statuses) {
        return materialActionMapper.selectList(new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getWorkOrderId, workOrderId)
                        .eq(ManufacturingMaterialAction::getActionType, actionType)
                        .eq(ManufacturingMaterialAction::getComponentSkuId, componentSkuId)
                        .in(ManufacturingMaterialAction::getStatus, statuses))
                .stream().map(ManufacturingMaterialAction::getActualQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumReturns(Long tenantId, ManufacturingMaterialAction original) {
        return materialActionMapper.selectList(new LambdaQueryWrapper<ManufacturingMaterialAction>()
                        .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                        .eq(ManufacturingMaterialAction::getActionType, "RETURN")
                        .eq(ManufacturingMaterialAction::getOriginalIssueActionId,
                                original.getSourceActionId())
                        .in(ManufacturingMaterialAction::getStatus,
                                List.of("PENDING", "APPLIED")))
                .stream().map(ManufacturingMaterialAction::getActualQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumCompletions(Long tenantId, Long workOrderId) {
        return completionMapper.selectList(new LambdaQueryWrapper<ManufacturingCompletion>()
                        .eq(ManufacturingCompletion::getTenantId, tenantId)
                        .eq(ManufacturingCompletion::getWorkOrderId, workOrderId))
                .stream().map(ManufacturingCompletion::getCompletedQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumQcFailed(Long tenantId, Long workOrderId) {
        return qcResultMapper.selectList(new LambdaQueryWrapper<ManufacturingQcResult>()
                        .eq(ManufacturingQcResult::getTenantId, tenantId)
                        .eq(ManufacturingQcResult::getWorkOrderId, workOrderId))
                .stream().map(ManufacturingQcResult::getFailedQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private ManufacturingExecutionDtos.WorkOrderView view(
            Long tenantId, ManufacturingWorkOrder workOrder) {
        ManufacturingExecutionDtos.WorkOrderView view =
                new ManufacturingExecutionDtos.WorkOrderView();
        view.setId(workOrder.getId());
        view.setWorkOrderNo(workOrder.getWorkOrderNo());
        view.setProductSkuCode(workOrder.getProductSkuCode());
        view.setProductSkuName(workOrder.getProductSkuName());
        view.setQuantity(workOrder.getQuantity().toPlainString());
        view.setStatus(workOrder.getStatus());
        view.setDueDate(workOrder.getDueDate() == null ? null
                : workOrder.getDueDate().toString());
        view.setBomVersionId(workOrder.getBomVersionId() == null ? null
                : workOrder.getBomVersionId().toString());
        BigDecimal collectedCost = sumCollectedCost(tenantId, workOrder.getId());
        BigDecimal allocatedCost = sumCompletionValues(tenantId, workOrder.getId())
                .add(sumScrapPosted(tenantId, workOrder.getId()));
        view.setCollectedCost(collectedCost.toPlainString());
        view.setAllocatedCost(allocatedCost.toPlainString());
        view.setEndingWip(collectedCost.subtract(allocatedCost).toPlainString());
        List<ManufacturingIssuePlan> plans = issuePlanMapper.selectList(
                new LambdaQueryWrapper<ManufacturingIssuePlan>()
                        .eq(ManufacturingIssuePlan::getTenantId, tenantId)
                        .eq(ManufacturingIssuePlan::getWorkOrderId, workOrder.getId())
                        .orderByAsc(ManufacturingIssuePlan::getId));
        List<ManufacturingExecutionDtos.IssuePlanView> planViews = new ArrayList<>();
        for (ManufacturingIssuePlan plan : plans) {
            ManufacturingExecutionDtos.IssuePlanView line =
                    new ManufacturingExecutionDtos.IssuePlanView();
            line.setComponentSkuId(plan.getComponentSkuId());
            line.setComponentSkuCode(plan.getComponentSkuCode());
            line.setComponentSkuName(plan.getComponentSkuName());
            line.setPlannedQty(plan.getPlannedQty().toPlainString());
            line.setUnit(plan.getUnit());
            BigDecimal issued = sumActions(tenantId, workOrder.getId(),
                    plan.getComponentSkuId(), "ISSUE", List.of("PENDING", "APPLIED"));
            BigDecimal returned = materialActionMapper.selectList(
                            new LambdaQueryWrapper<ManufacturingMaterialAction>()
                                    .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                                    .eq(ManufacturingMaterialAction::getWorkOrderId,
                                            workOrder.getId())
                                    .eq(ManufacturingMaterialAction::getActionType, "RETURN")
                                    .eq(ManufacturingMaterialAction::getComponentSkuId,
                                            plan.getComponentSkuId())
                                    .in(ManufacturingMaterialAction::getStatus,
                                            List.of("PENDING", "APPLIED")))
                    .stream().map(ManufacturingMaterialAction::getActualQty)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            line.setIssuedQty(issued.toPlainString());
            line.setReturnedQty(returned.toPlainString());
            line.setRemainingQty(plan.getPlannedQty().subtract(issued).add(returned)
                    .toPlainString());
            planViews.add(line);
        }
        view.setIssuePlans(planViews);
        view.setOperations(woOperationMapper.selectList(
                        new LambdaQueryWrapper<ManufacturingWoOperation>()
                                .eq(ManufacturingWoOperation::getTenantId, tenantId)
                                .eq(ManufacturingWoOperation::getWorkOrderId, workOrder.getId())
                                .orderByAsc(ManufacturingWoOperation::getOperationNo))
                .stream().map(this::operationView).toList());
        view.setMaterials(materialActionMapper.selectList(
                        new LambdaQueryWrapper<ManufacturingMaterialAction>()
                                .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                                .eq(ManufacturingMaterialAction::getWorkOrderId, workOrder.getId())
                                .orderByAsc(ManufacturingMaterialAction::getId))
                .stream().map(this::materialView).toList());
        view.setQcResults(qcResultMapper.selectList(
                        new LambdaQueryWrapper<ManufacturingQcResult>()
                                .eq(ManufacturingQcResult::getTenantId, tenantId)
                                .eq(ManufacturingQcResult::getWorkOrderId, workOrder.getId())
                                .orderByAsc(ManufacturingQcResult::getId))
                .stream().map(this::qcView).toList());
        view.setCompletions(completionMapper.selectList(
                        new LambdaQueryWrapper<ManufacturingCompletion>()
                                .eq(ManufacturingCompletion::getTenantId, tenantId)
                                .eq(ManufacturingCompletion::getWorkOrderId, workOrder.getId())
                                .orderByAsc(ManufacturingCompletion::getId))
                .stream().map(this::completionView).toList());
        view.setCompletedQty(sumCompletions(tenantId, workOrder.getId()).toPlainString());
        view.setFailedQty(sumQcFailed(tenantId, workOrder.getId()).toPlainString());
        return view;
    }

    private ManufacturingExecutionDtos.OperationView operationView(
            ManufacturingWoOperation operation) {
        ManufacturingExecutionDtos.OperationView view =
                new ManufacturingExecutionDtos.OperationView();
        view.setId(operation.getId());
        view.setOperationNo(operation.getOperationNo());
        view.setOperationName(operation.getOperationName());
        view.setWorkCenterId(operation.getWorkCenterId());
        view.setSetupMinutes(operation.getSetupMinutes() == null ? null
                : operation.getSetupMinutes().toPlainString());
        view.setRunMinutesPerUnit(operation.getRunMinutesPerUnit() == null ? null
                : operation.getRunMinutesPerUnit().toPlainString());
        view.setStatus(operation.getStatus());
        view.setConfirmedQty(operation.getConfirmedQty() == null ? null
                : operation.getConfirmedQty().toPlainString());
        view.setConfirmedMinutes(operation.getConfirmedMinutes() == null ? null
                : operation.getConfirmedMinutes().toPlainString());
        view.setConfirmedActionId(operation.getConfirmedActionId());
        return view;
    }

    private ManufacturingExecutionDtos.MaterialActionView materialView(
            ManufacturingMaterialAction action) {
        ManufacturingExecutionDtos.MaterialActionView view =
                new ManufacturingExecutionDtos.MaterialActionView();
        view.setId(action.getId());
        view.setWorkOrderId(action.getWorkOrderId());
        view.setActionType(action.getActionType());
        view.setComponentSkuId(action.getComponentSkuId());
        view.setComponentSkuCode(action.getComponentSkuCode());
        view.setComponentSkuName(action.getComponentSkuName());
        view.setPlannedQty(action.getPlannedQty() == null ? null
                : action.getPlannedQty().toPlainString());
        view.setActualQty(action.getActualQty() == null ? null
                : action.getActualQty().toPlainString());
        view.setBatchNo(action.getBatchNo());
        view.setMovementId(action.getMovementId());
        view.setUnitCost(action.getUnitCost() == null ? null
                : action.getUnitCost().toPlainString());
        view.setValue(action.getValue() == null ? null : action.getValue().toPlainString());
        view.setStatus(action.getStatus());
        view.setFailureMessage(action.getFailureMessage());
        view.setSourceActionId(action.getSourceActionId());
        view.setOriginalIssueActionId(action.getOriginalIssueActionId());
        if ("APPLIED".equals(action.getStatus())) {
            List<MaterialBatchAllocation> parts = readTraceJson(action.getBatchAllocations(), MATERIAL_ALLOCATIONS);
            view.setBatchAllocations(parts);
            view.setBatchAllocationStatus(parts != null ? "RECORDED"
                    : hasLegacyIssueBatch(action) ? "HISTORICAL_EXPLICIT" : "HISTORICAL_UNKNOWN");
        }
        return view;
    }

    private ManufacturingExecutionDtos.QcResultView qcView(ManufacturingQcResult result) {
        ManufacturingExecutionDtos.QcResultView view =
                new ManufacturingExecutionDtos.QcResultView();
        view.setId(result.getId());
        view.setInspectedQty(result.getInspectedQty().toPlainString());
        view.setPassedQty(result.getPassedQty().toPlainString());
        view.setFailedQty(result.getFailedQty().toPlainString());
        view.setDisposition(result.getDisposition());
        view.setBatchNo(result.getBatchNo());
        view.setInspector(result.getInspector());
        view.setRemark(result.getRemark());
        view.setSourceActionId(result.getSourceActionId());
        return view;
    }

    private ManufacturingExecutionDtos.CompletionView completionView(
            ManufacturingCompletion completion) {
        ManufacturingExecutionDtos.CompletionView view =
                new ManufacturingExecutionDtos.CompletionView();
        view.setId(completion.getId());
        view.setQcResultId(completion.getQcResultId());
        view.setCompletedQty(completion.getCompletedQty().toPlainString());
        view.setFgBatchNo(completion.getFgBatchNo());
        view.setUnitCost(completion.getUnitCost().toPlainString());
        view.setValue(completion.getValue().toPlainString());
        view.setMovementId(completion.getMovementId());
        view.setStatus(completion.getStatus());
        view.setSourceActionId(completion.getSourceActionId());
        return view;
    }

    private ManufacturingExecutionDtos.GenealogyView genealogyView(
            ManufacturingBatchGenealogy genealogy) {
        ManufacturingExecutionDtos.GenealogyView view =
                new ManufacturingExecutionDtos.GenealogyView();
        view.setId(genealogy.getId());
        view.setCompletionId(genealogy.getCompletionId());
        view.setFgBatchNo(genealogy.getFgBatchNo());
        view.setComponentSkuCode(genealogy.getComponentSkuCode());
        view.setComponentBatchNo(genealogy.getComponentBatchNo());
        view.setComponentBatchId(genealogy.getComponentBatchId());
        view.setConsumedQty(genealogy.getConsumedQty().toPlainString());
        view.setIssueMovementId(genealogy.getIssueMovementId());
        view.setIssueAllocationId(genealogy.getIssueAllocationId());
        view.setIssuedQty(genealogy.getIssuedQty() == null ? null : genealogy.getIssuedQty().toPlainString());
        view.setReturnSources(readTraceJson(genealogy.getReturnSources(), RETURN_SOURCES));
        return view;
    }

    private String failureMessage(Exception exception) {
        if (exception instanceof FeignException feignException) {
            return "库存服务调用失败: HTTP " + feignException.status();
        }
        return exception.getMessage();
    }

    private BigDecimal positive(String value, String label) {
        BigDecimal parsed = parse(value, label);
        if (parsed.signum() <= 0) {
            throw new BusinessException(400, label + "必须为正数");
        }
        return parsed;
    }

    private BigDecimal nonNegative(String value, String label) {
        BigDecimal parsed = parse(value, label);
        if (parsed.signum() < 0) {
            throw new BusinessException(400, label + "不能为负数");
        }
        return parsed;
    }

    private BigDecimal parse(String value, String label) {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, label + "格式无效");
        }
    }

    private LocalDateTime parseDate(String value) {
        if (value == null || value.isBlank()) {
            return LocalDateTime.now();
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (Exception exception) {
            try {
                return LocalDate.parse(value).atStartOfDay();
            } catch (Exception ignored) {
                return LocalDateTime.now();
            }
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 500 ? value.substring(0, 500) : value;
    }
}
