package com.omni.procurement.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.procurement.domain.PurchaseOrderStateMachine;
import com.omni.procurement.dto.GoodsReceiptContracts;
import com.omni.procurement.dto.PurchaseReturnRequests;
import com.omni.procurement.dto.PurchaseReturnViews;
import com.omni.procurement.entity.ProcGoodsReceipt;
import com.omni.procurement.entity.ProcGoodsReceiptLine;
import com.omni.procurement.entity.ProcPurchaseOrder;
import com.omni.procurement.entity.ProcPurchaseReturn;
import com.omni.procurement.mapper.ProcGoodsReceiptLineMapper;
import com.omni.procurement.mapper.ProcGoodsReceiptMapper;
import com.omni.procurement.mapper.ProcPurchaseOrderMapper;
import com.omni.procurement.mapper.ProcPurchaseReturnMapper;
import com.omni.procurement.metrics.ProcurementMetrics;
import com.omni.procurement.metrics.ProcurementMetrics.ReturnDisposition;
import com.omni.procurement.service.PurchaseOrderService;
import com.omni.procurement.service.PurchaseReturnService;
import com.omni.procurement.service.support.ProcAuditSupport;
import com.omni.procurement.service.support.ProcRecordAccessGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 采购退货服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseReturnServiceImpl implements PurchaseReturnService {

    private static final String BINDING = "procurement-warehouse-return-out-0";
    private static final String REQUESTED_EVENT = "procurement.supplier-return.requested.v1";
    private static final String CONFIRMED_EVENT = "inventory.supplier-return.confirmed.v1";
    private static final Set<String> RETURNABLE_ORDER_STATUSES = Set.of(
            PurchaseOrderStateMachine.CONFIRMED, PurchaseOrderStateMachine.PARTIAL_RECEIVED,
            PurchaseOrderStateMachine.RECEIVED, PurchaseOrderStateMachine.CLOSED);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ProcPurchaseReturnMapper returnMapper;
    private final ProcPurchaseOrderMapper orderMapper;
    private final ProcGoodsReceiptMapper receiptMapper;
    private final ProcGoodsReceiptLineMapper receiptLineMapper;
    private final PurchaseOrderService purchaseOrderService;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ProcRecordAccessGuard accessGuard;

    /** 试点仓默认编码；多仓上线后从收货快照读取。 */
    @Value("${omni.procurement.pilot-warehouse-code:WH-PILOT-01}")
    private String pilotWarehouseCode = "WH-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public PurchaseReturnViews.ReturnVO create(PurchaseReturnRequests.CreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseReturn existing = findByRequest(tenantId, request.getRequestId());
        if (existing != null) {
            requireVisibleOrder(tenantId, existing.getPoId());
            return replay(existing, request);
        }
        ProcGoodsReceiptLine line = receiptLineMapper.selectById(request.getReceiptLineId());
        if (line == null) {
            throw new BusinessException(409, "收货行不存在");
        }
        ProcGoodsReceipt receipt = receiptMapper.selectById(line.getGoodsReceiptId());
        if (receipt == null || !"CONFIRMED".equals(receipt.getStatus())) {
            throw new BusinessException(409, "仅已确认收货可以退货");
        }
        ProcPurchaseOrder order = orderMapper.selectForUpdate(tenantId, receipt.getPoId());
        order = accessGuard.requireVisible(order, "采购订单不存在");
        existing = findByRequest(tenantId, request.getRequestId());
        if (existing != null) {
            if (!order.getId().equals(existing.getPoId())) {
                throw new BusinessException(409, "相同退货请求 ID 提交了不同内容");
            }
            return replay(existing, request);
        }
        if (!RETURNABLE_ORDER_STATUSES.contains(order.getStatus())) {
            throw new BusinessException(409, "采购订单状态不允许退货");
        }
        if (!"PASS".equals(line.getQualityStatus())) {
            throw new BusinessException(409, "仅质检合格的行可以退回");
        }
        BigDecimal quantity = request.getQuantity();
        BigDecimal occupied = returnMapper
                .selectActiveForUpdate(tenantId, line.getId()).stream()
                .map(ProcPurchaseReturn::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal returnable = line.getReceivedQuantity().subtract(occupied);
        if (returnable.compareTo(quantity) < 0) {
            throw new BusinessException(409, "退货数量超过可退上限");
        }
        ProcPurchaseReturn entity = new ProcPurchaseReturn();
        entity.setTenantId(tenantId);
        entity.setReturnNo("TMP-" + UUID.randomUUID());
        entity.setPoId(order.getId());
        entity.setReceiptId(receipt.getId());
        entity.setReceiptLineId(line.getId());
        entity.setPoLineId(line.getPoLineId());
        entity.setProjectId(line.getProjectId());
        entity.setMaterialId(line.getMaterialId());
        entity.setMaterialCode(line.getMaterialCode());
        entity.setMaterialName(line.getMaterialName());
        entity.setUnit(line.getUnit());
        entity.setLegalEntityCode(order.getLegalEntityCode());
        entity.setWarehouseCode(pilotWarehouseCode);
        entity.setQuantity(quantity);
        entity.setReason(request.getReason());
        entity.setReturnType(returnType(request));
        entity.setStatus("REQUESTED");
        entity.setRequestId(request.getRequestId());
        entity.setOwnerUserId(order.getOwnerUserId());
        entity.setOwnerUnitId(order.getOwnerUnitId());
        entity.setVersion(0);
        entity.setDeleted(0);
        ProcAuditSupport.created(entity);
        entity.setCreateTime(entity.getCreateTime().withNano(0));
        try {
            returnMapper.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "退货请求 ID 已占用，请核对原动作");
        }
        String returnNo = "PR-" + tenantId + "-" + entity.getId();
        returnMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseReturn>()
                .eq(ProcPurchaseReturn::getTenantId, tenantId)
                .eq(ProcPurchaseReturn::getId, entity.getId())
                .set(ProcPurchaseReturn::getReturnNo, returnNo));
        entity.setReturnNo(returnNo);
        publishRequested(entity, line);
        return toView(entity, null);
    }

    private PurchaseReturnViews.ReturnVO replay(ProcPurchaseReturn existing, PurchaseReturnRequests.CreateRequest request) {
        if (!existing.getReceiptLineId().equals(request.getReceiptLineId())
                || existing.getQuantity().compareTo(request.getQuantity()) != 0
                || !existing.getReason().equals(request.getReason()) || !existing.getReturnType().equals(returnType(request))) {
            throw new BusinessException(409, "相同退货请求 ID 提交了不同内容");
        }
        return toView(existing, replacementOrders(existing.getTenantId(), List.of(existing)).get(existing.getId()));
    }

    private String returnType(PurchaseReturnRequests.CreateRequest request) {
        return request.getReturnType() == null ? "CREDIT" : request.getReturnType();
    }

    private ProcPurchaseReturn findByRequest(Long tenantId, String requestId) {
        return returnMapper.selectOne(new LambdaQueryWrapper<ProcPurchaseReturn>()
                .eq(ProcPurchaseReturn::getTenantId, tenantId).eq(ProcPurchaseReturn::getRequestId, requestId));
    }

    /** {@inheritDoc} */
    @Override
    public List<PurchaseReturnViews.ReturnVO> listByPo(Long poId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireVisibleOrder(tenantId, poId);
        List<ProcPurchaseReturn> rows = returnMapper.selectList(new LambdaQueryWrapper<ProcPurchaseReturn>()
                .eq(ProcPurchaseReturn::getTenantId, tenantId)
                .eq(ProcPurchaseReturn::getPoId, poId)
                .orderByAsc(ProcPurchaseReturn::getId));
        Map<Long, ProcPurchaseOrder> replacements = replacementOrders(tenantId, rows);
        return rows.stream().map(row -> toView(row, replacements.get(row.getId()))).toList();
    }

    private void requireVisibleOrder(Long tenantId, Long poId) {
        accessGuard.requireVisible(orderMapper.selectOne(
                new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .eq(ProcPurchaseOrder::getId, poId)
                        .eq(ProcPurchaseOrder::getDeleted, 0)), "采购订单不存在");
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PurchaseReturnViews.ReturnMatchContext matchContext(String requestId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProcPurchaseReturn returned = findByRequest(tenantId, requestId);
        if (returned == null || !Set.of("REQUESTED", "CONFIRMED").contains(returned.getStatus())) {
            throw new BusinessException(409, "采购退货缺少可核实的原请求");
        }
        var order = purchaseOrderService.matchContext(returned.getPoId());
        var line = order.getLines().stream().filter(item -> returned.getPoLineId().equals(item.getPoLineId()))
                .findFirst().orElseThrow(() -> new BusinessException(409, "采购退货缺少同订单的原采购行"));
        return new PurchaseReturnViews.ReturnMatchContext(returned.getRequestId(), returned.getReturnNo(),
                returned.getStatus(), returned.getReceiptLineId(),
                returned.getInventoryMovementId(), returned.getOriginalMovementId(), returned.getOriginalReceiptActionId(),
                returned.getQuantity().toPlainString(),
                returned.getValue() == null ? null : returned.getValue().toPlainString(),
                returned.getLegalEntityCode(), returned.getWarehouseCode(), order.getCurrencyCode(), line);
    }

    private Map<Long, ProcPurchaseOrder> replacementOrders(Long tenantId, List<ProcPurchaseReturn> returns) {
        if (returns.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = returns.stream().map(ProcPurchaseReturn::getId).toList();
        return orderMapper.selectList(new LambdaQueryWrapper<ProcPurchaseOrder>()
                        .eq(ProcPurchaseOrder::getTenantId, tenantId)
                        .in(ProcPurchaseOrder::getReplacementReturnId, ids)
                        .select(ProcPurchaseOrder::getId, ProcPurchaseOrder::getPoNo, ProcPurchaseOrder::getReplacementReturnId))
                .stream().collect(Collectors.toMap(ProcPurchaseOrder::getReplacementReturnId, Function.identity()));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void applyInventoryResult(Map<String, Object> event) {
        if (event == null) {
            return;
        }
        Object type = event.get("eventType");
        if (type == null || !CONFIRMED_EVENT.equals(type.toString())) {
            return;
        }
        Long tenantId = positiveId(event.get("tenantId"));
        Object payloadValue = event.get("payload");
        if (tenantId == null || !(payloadValue instanceof Map<?, ?> payload)) {
            throw new BusinessException(400, "库存退回结果缺少租户或载荷");
        }
        ServiceIdentityContext.set(
                new ServiceRequestIdentity(0L, tenantId, "inventory-return-result"));
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(0L, tenantId, "internal",
                tenantId, "ALL", Set.of(), null));
        try {
            applyInventoryResult(tenantId, payload);
        } finally {
            ServiceDataScopeContext.clear();
            ServiceIdentityContext.clear();
        }
    }

    private void applyInventoryResult(Long tenantId, Map<?, ?> payload) {
        Object requestValue = payload.get("requestId");
        if (requestValue == null) {
            throw new BusinessException(400, "库存退回结果缺少退货请求 ID");
        }
        String requestId = requestValue.toString();
        ProcPurchaseReturn source = findByRequest(tenantId, requestId);
        if (source == null) {
            throw new BusinessException(409, "库存退回对应退货单不存在");
        }
        ProcPurchaseOrder order = orderMapper.selectForUpdate(tenantId, source.getPoId());
        ProcPurchaseReturn entity = findByRequest(tenantId, requestId);
        if (order == null || entity == null) {
            throw new BusinessException(409, "库存退回对应采购单或退货单不存在");
        }
        Confirmation result = validateResult(entity, order, payload);
        if ("CONFIRMED".equals(entity.getStatus())) {
            requireResultReplay(entity, result);
            log.info("采购退货重复回执已复用，requestId={}", requestId);
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = returnMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseReturn>()
                .eq(ProcPurchaseReturn::getTenantId, tenantId)
                .eq(ProcPurchaseReturn::getId, entity.getId())
                .eq(ProcPurchaseReturn::getStatus, "REQUESTED")
                .set(ProcPurchaseReturn::getStatus, "CONFIRMED")
                .set(ProcPurchaseReturn::getUnitCost, result.unitCost())
                .set(ProcPurchaseReturn::getValue, result.value())
                .set(ProcPurchaseReturn::getInventoryMovementId, result.movementId())
                .set(ProcPurchaseReturn::getOriginalMovementId, result.originalMovementId())
                .set(ProcPurchaseReturn::getOriginalReceiptActionId, result.originalActionId())
                .set(ProcPurchaseReturn::getConfirmedTime, now)
                .set(ProcPurchaseReturn::getUpdateBy, ServiceIdentityContext.require().username())
                .set(ProcPurchaseReturn::getUpdateTime, now)
                .setSql("version = version + 1"));
        accessGuard.requireAffected(updated, "采购退货状态更新失败");
        entity.setStatus("CONFIRMED");
        ReturnDisposition disposition = completeOrderReturn(order, entity, now);
        ProcurementMetrics.recordReturnAfterCommit(disposition);
    }

    private ReturnDisposition completeOrderReturn(ProcPurchaseOrder order, ProcPurchaseReturn returned, LocalDateTime now) {
        boolean replacement = "REPLACEMENT".equals(returned.getReturnType());
        if (PurchaseOrderStateMachine.CLOSED.equals(order.getStatus())) {
            if (replacement) {
                purchaseOrderService.createClosedOrderReplacement(order, returned);
                return ReturnDisposition.CLOSED_REPLACEMENT;
            }
            return ReturnDisposition.REFUND;
        }
        boolean reopen = replacement && PurchaseOrderStateMachine.RECEIVED.equals(order.getStatus());
        int changed = orderMapper.update(null, new LambdaUpdateWrapper<ProcPurchaseOrder>()
                .eq(ProcPurchaseOrder::getTenantId, order.getTenantId())
                .eq(ProcPurchaseOrder::getId, order.getId())
                .eq(ProcPurchaseOrder::getVersion, order.getVersion())
                .set(reopen, ProcPurchaseOrder::getStatus, PurchaseOrderStateMachine.PARTIAL_RECEIVED)
                .set(reopen, ProcPurchaseOrder::getActualDeliveryDate, null)
                .set(ProcPurchaseOrder::getUpdateBy, ServiceIdentityContext.require().username())
                .set(ProcPurchaseOrder::getUpdateTime, now)
                .setSql("version = version + 1"));
        accessGuard.requireAffected(changed, "采购订单已变更，不能确认退货");
        return replacement ? ReturnDisposition.OPEN_REPLACEMENT : ReturnDisposition.REFUND;
    }

    private Confirmation validateResult(ProcPurchaseReturn entity, ProcPurchaseOrder order, Map<?, ?> payload) {
        if (!"CONFIRMED".equals(payload.get("status")) || !entity.getReturnNo().equals(payload.get("returnNo"))
                || !RETURNABLE_ORDER_STATUSES.contains(order.getStatus())
                || !entity.getLegalEntityCode().equals(order.getLegalEntityCode())) {
            throw new BusinessException(409, "库存退回状态、退货单或原订单归属不一致");
        }
        requireOptionalMatch(payload, "legalEntityCode", entity.getLegalEntityCode());
        requireOptionalMatch(payload, "warehouseCode", entity.getWarehouseCode());
        requireOptionalMatch(payload, "skuCode", entity.getMaterialCode());
        requireOptionalMatch(payload, "currencyCode", order.getCurrencyCode());
        requireOptionalMatch(payload, "purchaseOrderLineId", entity.getPoLineId().toString());
        requireOptionalMatch(payload, "sourceDocumentId", entity.getReturnNo());
        String receiptLineId = entity.getReceiptLineId().toString();
        requireOptionalMatch(payload, "sourceLineId", receiptLineId);
        BigDecimal quantity = decimal(payload.get("quantity"));
        BigDecimal unitCost = decimal(payload.get("unitCost"));
        BigDecimal value = decimal(payload.get("value"));
        Long movementId = positiveId(payload.get("movementId"));
        Long originalMovementId = positiveId(payload.get("reversalOfMovementId"));
        String originalAction = Objects.toString(payload.get("reversalOfSourceActionId"), null);
        if (quantity != null && quantity.compareTo(entity.getQuantity()) != 0
                || originalAction != null && !Set.of(receiptLineId + ":RECEIPT", receiptLineId + ":RELEASE").contains(originalAction)
                || movementId == null || unitCost == null || unitCost.signum() < 0 || value == null || value.signum() < 0) {
            throw new BusinessException(409, "库存退回数量、原收货动作或实际成本回执无效");
        }
        return new Confirmation(movementId, originalMovementId, originalAction, unitCost, value);
    }

    private void requireOptionalMatch(Map<?, ?> payload, String field, String expected) {
        Object provided = payload.get(field);
        if (provided != null && !expected.equals(provided.toString())) {
            throw new BusinessException(409, "库存退回来源不一致: " + field);
        }
    }

    private void requireResultReplay(ProcPurchaseReturn entity, Confirmation result) {
        if (entity.getInventoryMovementId() != null && !entity.getInventoryMovementId().equals(result.movementId())
                || entity.getUnitCost() != null && entity.getUnitCost().compareTo(result.unitCost()) != 0
                || entity.getValue() != null && entity.getValue().compareTo(result.value()) != 0
                || entity.getOriginalMovementId() != null && result.originalMovementId() != null
                    && !entity.getOriginalMovementId().equals(result.originalMovementId())
                || entity.getOriginalReceiptActionId() != null && result.originalActionId() != null
                    && !entity.getOriginalReceiptActionId().equals(result.originalActionId())) {
            throw new BusinessException(409, "重复退货回执与已确认结果不一致");
        }
    }

    private void publishRequested(ProcPurchaseReturn entity, ProcGoodsReceiptLine line) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", entity.getRequestId());
        payload.put("returnNo", entity.getReturnNo());
        payload.put("returnType", entity.getReturnType());
        payload.put("poId", entity.getPoId());
        payload.put("receiptId", entity.getReceiptId());
        payload.put("receiptLineId", entity.getReceiptLineId());
        payload.put("purchaseOrderLineId", line.getPoLineId());
        payload.put("originalReceiptActionId", line.getId() + ":RECEIPT");
        payload.put("legalEntityCode", entity.getLegalEntityCode());
        payload.put("warehouseCode", entity.getWarehouseCode());
        payload.put("skuCode", entity.getMaterialCode());
        payload.put("quantity", entity.getQuantity().toPlainString());
        payload.put("reason", entity.getReason());
        payload.put("businessDate", entity.getCreateTime().format(DATE_TIME));
        GoodsReceiptContracts.DomainEvent event = GoodsReceiptContracts.DomainEvent.builder()
                .eventId(eventId)
                .eventType(REQUESTED_EVENT)
                .occurredAt(LocalDateTime.now())
                .tenantId(entity.getTenantId())
                .payload(payload)
                .build();
        reliableMessageRelay.send(BINDING, event, entity.getTenantId(), eventId);
    }

    private PurchaseReturnViews.ReturnVO toView(ProcPurchaseReturn entity, ProcPurchaseOrder replacement) {
        PurchaseReturnViews.ReturnVO view = new PurchaseReturnViews.ReturnVO();
        view.setId(entity.getId());
        view.setReturnNo(entity.getReturnNo());
        view.setRequestId(entity.getRequestId());
        view.setPoId(entity.getPoId());
        view.setReceiptId(entity.getReceiptId());
        view.setReceiptLineId(entity.getReceiptLineId());
        view.setPoLineId(entity.getPoLineId());
        view.setProjectId(entity.getProjectId());
        view.setMaterialCode(entity.getMaterialCode());
        view.setMaterialName(entity.getMaterialName());
        view.setQuantity(entity.getQuantity().toPlainString());
        view.setReason(entity.getReason());
        view.setReturnType(entity.getReturnType());
        view.setStatus(entity.getStatus());
        view.setUnitCost(entity.getUnitCost() == null ? null : entity.getUnitCost().toPlainString());
        view.setValue(entity.getValue() == null ? null : entity.getValue().toPlainString());
        view.setInventoryMovementId(entity.getInventoryMovementId());
        view.setOriginalMovementId(entity.getOriginalMovementId());
        view.setOriginalReceiptActionId(entity.getOriginalReceiptActionId());
        view.setConfirmedTime(entity.getConfirmedTime() == null ? null
                : entity.getConfirmedTime().format(DATE_TIME));
        if (replacement != null) {
            view.setReplacementPoId(replacement.getId());
            view.setReplacementPoNo(replacement.getPoNo());
        }
        return view;
    }

    private BigDecimal decimal(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, "库存退回数字字段格式无效");
        }
    }

    private Long positiveId(Object value) {
        if (value == null) {
            return null;
        }
        try {
            long id = Long.parseLong(value.toString());
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, "库存退回标识格式无效");
        }
        throw new BusinessException(400, "库存退回标识必须为正数");
    }

    private record Confirmation(Long movementId, Long originalMovementId, String originalActionId,
                                BigDecimal unitCost, BigDecimal value) {
    }
}
