package com.omni.manufacturing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.manufacturing.client.DemandSupplyClients;
import com.omni.manufacturing.client.MasterInternalClient;
import com.omni.manufacturing.dto.ManufacturingDtos;
import com.omni.manufacturing.entity.ManufacturingIssuePlan;
import com.omni.manufacturing.entity.ManufacturingPlanLine;
import com.omni.manufacturing.entity.ManufacturingPlanRun;
import com.omni.manufacturing.entity.ManufacturingWorkOrder;
import com.omni.manufacturing.mapper.ManufacturingIssuePlanMapper;
import com.omni.manufacturing.mapper.ManufacturingPlanLineMapper;
import com.omni.manufacturing.mapper.ManufacturingPlanRunMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkOrderMapper;
import com.omni.manufacturing.service.ManufacturingEngineeringService;
import com.omni.manufacturing.service.ManufacturingPlanService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 物料计划实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManufacturingPlanServiceImpl implements ManufacturingPlanService {

    private final ManufacturingPlanRunMapper runMapper;
    private final ManufacturingPlanLineMapper lineMapper;
    private final ManufacturingWorkOrderMapper workOrderMapper;
    private final ManufacturingIssuePlanMapper issuePlanMapper;
    private final ManufacturingEngineeringService engineeringService;
    private final DemandSupplyClients.SalesClient salesClient;
    private final DemandSupplyClients.ProcurementClient procurementClient;
    private final DemandSupplyClients.InventoryClient inventoryClient;
    private final MasterInternalClient masterClient;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingDtos.PlanView run(ManufacturingDtos.PlanRunRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingPlanRun existing = runMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingPlanRun>()
                        .eq(ManufacturingPlanRun::getTenantId, tenantId)
                        .eq(ManufacturingPlanRun::getRequestId, request.getRequestId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return view(existing);
        }
        String legalEntityCode = request.getLegalEntityCode();
        DemandSupplyClients.DemandView demand = salesDemand(
                tenantId, request.getDemandFrom(), request.getDemandTo());
        List<DemandSupplyClients.DemandLine> demandLines = demand.getLines() == null ? List.of()
                : demand.getLines().stream()
                        .filter(line -> legalEntityCode.equals(line.getLegalEntityCode()))
                        .toList();
        Set<String> unmappedSupplyWarnings = new LinkedHashSet<>();
        Map<SupplyKey, BigDecimal> inTransit = openSupply(tenantId, legalEntityCode, unmappedSupplyWarnings);
        Map<String, BigDecimal> availableCache = new LinkedHashMap<>();
        ManufacturingPlanRun run = new ManufacturingPlanRun();
        run.setTenantId(tenantId);
        run.setLegalEntityCode(legalEntityCode);
        run.setRunNo("MRP-" + tenantId + "-" + System.currentTimeMillis());
        run.setRequestId(request.getRequestId());
        run.setDemandFrom(request.getDemandFrom());
        run.setDemandTo(request.getDemandTo());
        run.setStatus("COMPLETED");
        run.setInputWatermark("salesDemand=" + demandLines.size()
                + ",openSupply=" + inTransit.size() + ",warehouse=" + request.getWarehouseCode());
        run.setVersion(0);
        run.setDeleted(0);
        run.setCreateBy("manufacturing");
        run.setUpdateBy("manufacturing");
        runMapper.insert(run);
        int lineNo = 1;
        Map<Long, ComponentNeed> componentNeeds = new LinkedHashMap<>();
        for (DemandSupplyClients.DemandLine demandLine : demandLines) {
            BigDecimal demandQty = new BigDecimal(demandLine.getRemainingQty());
            LocalDate dueDate = LocalDate.parse(demandLine.getDueDate());
            BigDecimal available = available(tenantId, request.getWarehouseCode(),
                    demandLine.getSkuCode(), availableCache);
            BigDecimal transit = transit(inTransit, demandLine.getSkuId(),
                    demandLine.getSkuCode(), demandLine.getUnit());
            BigDecimal shortage = demandQty.subtract(available).subtract(transit)
                    .max(BigDecimal.ZERO);
            boolean hasBom = true;
            try {
                ManufacturingDtos.ExpansionView expansion = engineeringService.expand(
                        demandLine.getSkuId(), dueDate, demandQty);
                for (ManufacturingDtos.ExpansionLine line : expansion.getLines()) {
                    ComponentNeed need = componentNeeds.computeIfAbsent(
                            line.getSkuId(), key -> new ComponentNeed(
                                    line.getSkuId(), line.getSkuCode(), line.getSkuName(),
                                    line.getUnit()));
                    need.required = need.required.add(new BigDecimal(line.getRequiredQty()));
                }
            } catch (BusinessException exception) {
                if (exception.getCode() != 404) {
                    throw exception;
                }
                hasBom = false;
            }
            saveLine(tenantId, run.getId(), lineNo++, hasBom ? "WORK_ORDER" : "PURCHASE",
                    demandLine.getSkuId(), demandLine.getSkuCode(), demandLine.getSkuName(),
                    demandQty, available, transit, shortage, dueDate);
        }
        for (ComponentNeed need : componentNeeds.values()) {
            BigDecimal available = available(tenantId, request.getWarehouseCode(),
                    need.skuCode, availableCache);
            BigDecimal transit = transit(inTransit, need.skuId, need.skuCode, need.unit);
            BigDecimal shortage = need.required.subtract(available).subtract(transit)
                    .max(BigDecimal.ZERO);
            saveLine(tenantId, run.getId(), lineNo++, "PURCHASE", need.skuId,
                    need.skuCode, need.skuName, need.required, available, transit, shortage,
                    request.getDemandTo());
        }
        ManufacturingDtos.PlanView planView = view(run);
        planView.setUnmappedSupplyWarnings(List.copyOf(unmappedSupplyWarnings));
        return planView;
    }

    /** {@inheritDoc} */
    @Override
    public List<ManufacturingDtos.PlanView> plans() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return runMapper.selectList(new LambdaQueryWrapper<ManufacturingPlanRun>()
                        .eq(ManufacturingPlanRun::getTenantId, tenantId)
                        .orderByDesc(ManufacturingPlanRun::getId))
                .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ManufacturingDtos.PlanView confirm(
            Long id, ManufacturingDtos.PlanConfirmRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ManufacturingPlanRun run = runMapper.selectOne(
                new LambdaQueryWrapper<ManufacturingPlanRun>()
                        .eq(ManufacturingPlanRun::getTenantId, tenantId)
                        .eq(ManufacturingPlanRun::getId, id)
                        .last("LIMIT 1"));
        if (run == null) {
            throw new BusinessException(404, "计划不存在");
        }
        for (ManufacturingPlanLine line : lineMapper.selectList(
                new LambdaQueryWrapper<ManufacturingPlanLine>()
                        .eq(ManufacturingPlanLine::getTenantId, tenantId)
                        .eq(ManufacturingPlanLine::getPlanRunId, id)
                        .eq(ManufacturingPlanLine::getStatus, "SUGGESTED")
                        .eq(ManufacturingPlanLine::getSuggestionType, "WORK_ORDER"))) {
            if (line.getSuggestedQty().signum() == 0) {
                continue;
            }
            ManufacturingDtos.ExpansionView expansion = null;
            try {
                expansion = engineeringService.expand(
                        line.getSkuId(), line.getDueDate(), line.getSuggestedQty());
            } catch (BusinessException exception) {
                if (exception.getCode() != 404) {
                    throw exception;
                }
            }
            Long bomVersionId = expansion != null && !expansion.getLines().isEmpty()
                    ? expansion.getLines().get(0).getBomVersionId() : null;
            ManufacturingWorkOrder workOrder = new ManufacturingWorkOrder();
            workOrder.setTenantId(tenantId);
            workOrder.setLegalEntityCode(run.getLegalEntityCode());
            workOrder.setWorkOrderNo("WO-" + tenantId + "-" + line.getId());
            workOrder.setSourcePlanLineId(line.getId());
            workOrder.setProductSkuId(line.getSkuId());
            workOrder.setProductSkuCode(line.getSkuCode());
            workOrder.setProductSkuName(line.getSkuName());
            workOrder.setBomVersionId(bomVersionId);
            workOrder.setQuantity(line.getSuggestedQty());
            workOrder.setDueDate(line.getDueDate());
            workOrder.setStatus("CREATED");
            workOrder.setConfirmedActionId(request.getActionId());
            workOrder.setVersion(0);
            workOrder.setDeleted(0);
            workOrder.setCreateBy("manufacturing");
            workOrder.setUpdateBy("manufacturing");
            try {
                workOrderMapper.insert(workOrder);
            } catch (DuplicateKeyException ignored) {
                // 同一计划行只生成一张工单
            }
            ManufacturingWorkOrder persisted = workOrderMapper.selectOne(
                    new LambdaQueryWrapper<ManufacturingWorkOrder>()
                            .eq(ManufacturingWorkOrder::getTenantId, tenantId)
                            .eq(ManufacturingWorkOrder::getSourcePlanLineId, line.getId())
                            .last("LIMIT 1"));
            if (persisted != null && expansion != null) {
                for (ManufacturingDtos.ExpansionLine component : expansion.getLines()) {
                    if (component.getLevel() != 1) {
                        continue;
                    }
                    ManufacturingIssuePlan issuePlan = new ManufacturingIssuePlan();
                    issuePlan.setTenantId(tenantId);
                    issuePlan.setWorkOrderId(persisted.getId());
                    issuePlan.setBomVersionId(component.getBomVersionId());
                    issuePlan.setComponentSkuId(component.getSkuId());
                    issuePlan.setComponentSkuCode(component.getSkuCode());
                    issuePlan.setComponentSkuName(component.getSkuName());
                    issuePlan.setPlannedQty(new BigDecimal(component.getRequiredQty()));
                    issuePlan.setUnit(component.getUnit());
                    issuePlan.setActionKey("ISSUEPLAN:" + persisted.getId()
                            + ":" + component.getSkuId());
                    issuePlan.setVersion(0);
                    issuePlan.setDeleted(0);
                    issuePlan.setCreateBy("manufacturing");
                    issuePlan.setUpdateBy("manufacturing");
                    try {
                        issuePlanMapper.insert(issuePlan);
                    } catch (DuplicateKeyException ignored) {
                        // 同一工单同一组件只一条领料计划
                    }
                }
            }
        }
        lineMapper.update(null, new LambdaUpdateWrapper<ManufacturingPlanLine>()
                .eq(ManufacturingPlanLine::getTenantId, tenantId)
                .eq(ManufacturingPlanLine::getPlanRunId, id)
                .eq(ManufacturingPlanLine::getStatus, "SUGGESTED")
                .set(ManufacturingPlanLine::getStatus, "CONFIRMED")
                .set(ManufacturingPlanLine::getConfirmedActionId, request.getActionId())
                .setSql("version = version + 1"));
        return view(run);
    }

    private void saveLine(
            Long tenantId, Long runId, int lineNo, String type, Long skuId,
            String skuCode, String skuName, BigDecimal demand, BigDecimal available,
            BigDecimal transit, BigDecimal shortage, LocalDate dueDate) {
        ManufacturingPlanLine line = new ManufacturingPlanLine();
        line.setTenantId(tenantId);
        line.setPlanRunId(runId);
        line.setLineNo(lineNo);
        line.setSuggestionType(type);
        line.setSkuId(skuId);
        line.setSkuCode(skuCode);
        line.setSkuName(skuName);
        line.setDemandQty(scale(demand));
        line.setAvailableQty(scale(available));
        line.setInTransitQty(scale(transit));
        line.setShortageQty(scale(shortage));
        line.setSuggestedQty(scale(shortage));
        line.setDueDate(dueDate);
        line.setStatus("SUGGESTED");
        line.setVersion(0);
        line.setDeleted(0);
        line.setCreateBy("manufacturing");
        line.setUpdateBy("manufacturing");
        lineMapper.insert(line);
    }

    private BigDecimal available(
            Long tenantId, String warehouseCode, String skuCode,
            Map<String, BigDecimal> cache) {
        return cache.computeIfAbsent(skuCode, key -> {
            try {
                R<DemandSupplyClients.InventoryBalance> response =
                        inventoryClient.balance(tenantId, tenantId, warehouseCode, key);
                if (response == null || response.getCode() != 200 || response.getData() == null
                        || response.getData().getAvailableQty() == null) {
                    return BigDecimal.ZERO;
                }
                return new BigDecimal(response.getData().getAvailableQty());
            } catch (FeignException exception) {
                throw new BusinessException(503, "库存服务暂时不可用");
            }
        });
    }

    private DemandSupplyClients.DemandView salesDemand(
            Long tenantId, LocalDate from, LocalDate to) {
        try {
            R<DemandSupplyClients.DemandView> response =
                    salesClient.demand(tenantId, tenantId, from.toString(), to.toString());
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new BusinessException(503, "销售需求服务暂时不可用");
            }
            return response.getData();
        } catch (FeignException exception) {
            throw new BusinessException(503, "销售需求服务暂时不可用");
        }
    }

    private Map<SupplyKey, BigDecimal> openSupply(
            Long tenantId, String legalEntityCode, Set<String> unmappedSupplyWarnings) {
        List<DemandSupplyClients.SupplyLine> lines;
        try {
            R<List<DemandSupplyClients.SupplyLine>> response =
                    procurementClient.openSupply(tenantId, tenantId, legalEntityCode);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                throw new BusinessException(503, "采购供给服务暂时不可用");
            }
            lines = response.getData();
        } catch (FeignException exception) {
            throw new BusinessException(503, "采购供给服务暂时不可用");
        }
        Map<SupplyKey, BigDecimal> result = new LinkedHashMap<>();
        Map<String, Optional<Long>> mappings = new LinkedHashMap<>();
        for (DemandSupplyClients.SupplyLine line : lines) {
            if (!legalEntityCode.equals(line.legalEntityCode()) || !StringUtils.hasText(line.materialId())
                    || !StringUtils.hasText(line.materialCode()) || !StringUtils.hasText(line.unit())) {
                throw new BusinessException(503, "采购在途缺少匹配的法人或物料范围");
            }
            Long skuId = mappings.computeIfAbsent(line.materialId(), source -> resolveSku(tenantId, source))
                    .or(() -> mappings.computeIfAbsent(
                            line.materialCode(), source -> resolveSku(tenantId, source)))
                    .orElse(null);
            if (skuId == null) {
                log.warn("MRP 采购在途物料未建立主数据 SKU 映射: tenantId={}, materialId={}, materialCode={}",
                        tenantId, line.materialId(), line.materialCode());
                unmappedSupplyWarnings.add(line.materialCode() + " (ID:" + line.materialId() + ")");
            }
            SupplyKey key = skuId == null
                    ? new SupplyKey(null, line.materialCode(), line.unit())
                    : new SupplyKey(skuId, null, line.unit());
            result.merge(key, new BigDecimal(line.remainingQty()), BigDecimal::add);
        }
        return result;
    }

    private Optional<Long> resolveSku(Long tenantId, String sourceId) {
        try {
            R<MasterInternalClient.SourceMapping> response =
                    masterClient.resolve(tenantId, tenantId, "PROCUREMENT", "MATERIAL", sourceId);
            if (response != null && response.getCode() == 404) {
                return Optional.empty();
            }
            MasterInternalClient.SourceMapping mapping = response == null ? null : response.getData();
            if (response == null || response.getCode() != 200 || mapping == null
                    || !"ACTIVE".equals(mapping.status()) || !"SKU".equals(mapping.targetType())
                    || mapping.targetId() == null || mapping.targetId() <= 0) {
                throw new BusinessException(503, "采购物料的主数据映射不可用");
            }
            return Optional.of(mapping.targetId());
        } catch (FeignException exception) {
            throw new BusinessException(503, "物料映射服务暂时不可用");
        }
    }

    private BigDecimal transit(
            Map<SupplyKey, BigDecimal> supply, Long skuId, String skuCode, String unit) {
        return supply.getOrDefault(new SupplyKey(skuId, null, unit), BigDecimal.ZERO)
                .add(supply.getOrDefault(new SupplyKey(null, skuCode, unit), BigDecimal.ZERO));
    }

    private ManufacturingDtos.PlanView view(ManufacturingPlanRun run) {
        ManufacturingDtos.PlanView view = new ManufacturingDtos.PlanView();
        view.setId(run.getId());
        view.setRunNo(run.getRunNo());
        view.setRequestId(run.getRequestId());
        view.setDemandFrom(run.getDemandFrom().toString());
        view.setDemandTo(run.getDemandTo().toString());
        view.setStatus(run.getStatus());
        view.setInputWatermark(run.getInputWatermark());
        view.setLines(lineMapper.selectList(new LambdaQueryWrapper<ManufacturingPlanLine>()
                        .eq(ManufacturingPlanLine::getTenantId, run.getTenantId())
                        .eq(ManufacturingPlanLine::getPlanRunId, run.getId())
                        .orderByAsc(ManufacturingPlanLine::getLineNo))
                .stream().map(line -> {
                    ManufacturingDtos.PlanLineView row = new ManufacturingDtos.PlanLineView();
                    row.setId(line.getId());
                    row.setLineNo(line.getLineNo());
                    row.setSuggestionType(line.getSuggestionType());
                    row.setSkuId(line.getSkuId());
                    row.setSkuCode(line.getSkuCode());
                    row.setSkuName(line.getSkuName());
                    row.setDemandQty(line.getDemandQty().toPlainString());
                    row.setAvailableQty(line.getAvailableQty().toPlainString());
                    row.setInTransitQty(line.getInTransitQty().toPlainString());
                    row.setShortageQty(line.getShortageQty().toPlainString());
                    row.setSuggestedQty(line.getSuggestedQty().toPlainString());
                    row.setDueDate(line.getDueDate().toString());
                    row.setStatus(line.getStatus());
                    row.setConfirmedActionId(line.getConfirmedActionId());
                    return row;
                }).toList());
        return view;
    }

    private BigDecimal scale(BigDecimal value) {
        return value.setScale(6, RoundingMode.HALF_UP);
    }

    private record SupplyKey(Long skuId, String skuCode, String unit) {
    }

    private static class ComponentNeed {
        private final Long skuId;
        private final String skuCode;
        private final String skuName;
        private final String unit;
        private BigDecimal required = BigDecimal.ZERO;

        private ComponentNeed(Long skuId, String skuCode, String skuName, String unit) {
            this.skuId = skuId;
            this.skuCode = skuCode;
            this.skuName = skuName;
            this.unit = unit;
        }
    }
}
