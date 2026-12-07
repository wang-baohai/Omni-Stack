package com.omni.manufacturing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.WipLine;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.WipSource;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.WipSummaryView;
import com.omni.manufacturing.entity.ManufacturingCompletion;
import com.omni.manufacturing.entity.ManufacturingCostAllocation;
import com.omni.manufacturing.entity.ManufacturingCostCollection;
import com.omni.manufacturing.entity.ManufacturingMaterialAction;
import com.omni.manufacturing.entity.ManufacturingWorkOrder;
import com.omni.manufacturing.mapper.ManufacturingCompletionMapper;
import com.omni.manufacturing.mapper.ManufacturingCostAllocationMapper;
import com.omni.manufacturing.mapper.ManufacturingCostCollectionMapper;
import com.omni.manufacturing.mapper.ManufacturingMaterialActionMapper;
import com.omni.manufacturing.mapper.ManufacturingWorkOrderMapper;
import com.omni.manufacturing.service.ManufacturingWipService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 以工单法人及可核实业务日期归集在制成本。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManufacturingWipServiceImpl implements ManufacturingWipService {

    private static final String BASIS = "business-date-v1";
    private static final String PERIOD_FORMAT = "[0-9]{4}-(0[1-9]|1[0-2])";
    private static final String MATERIAL = "MATERIAL";
    private static final String COMPLETION = "COMPLETION";
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ManufacturingWorkOrderMapper workOrderMapper;
    private final ManufacturingMaterialActionMapper materialMapper;
    private final ManufacturingCostCollectionMapper collectionMapper;
    private final ManufacturingCompletionMapper completionMapper;
    private final ManufacturingCostAllocationMapper allocationMapper;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WipSummaryView summary(Long tenantId, String legalEntityCode, String period, LocalDate asOfDate) {
        if (legalEntityCode == null || legalEntityCode.isBlank() || legalEntityCode.length() > 64
                || period == null || !period.matches(PERIOD_FORMAT)) {
            throw new BusinessException(400, "法人编码或期间格式无效");
        }
        YearMonth month = YearMonth.parse(period);
        LocalDate cutoff = asOfDate == null ? month.atEndOfMonth() : asOfDate;
        if (!YearMonth.from(cutoff).equals(month)) {
            throw new BusinessException(400, "在制截止日期须属于所选期间");
        }
        Map<Long, ManufacturingWorkOrder> orders = workOrderMapper.selectList(
                new LambdaQueryWrapper<ManufacturingWorkOrder>()
                        .select(ManufacturingWorkOrder::getId, ManufacturingWorkOrder::getLegalEntityCode,
                                ManufacturingWorkOrder::getWorkOrderNo, ManufacturingWorkOrder::getStatus)
                        .eq(ManufacturingWorkOrder::getTenantId, tenantId))
                .stream().collect(Collectors.toMap(ManufacturingWorkOrder::getId, Function.identity()));
        Summary summary = new Summary(legalEntityCode, month, cutoff, orders);
        readCollections(tenantId, summary);
        readAllocations(tenantId, summary);
        if (summary.sourceGaps > 0) {
            log.warn("在制摘要存在来源缺口: tenantId={}, legalEntity={}, period={}, count={}",
                    tenantId, legalEntityCode, period, summary.sourceGaps);
        }
        WipSummaryView result = summary.view(tenantId);
        result.setWatermark(watermark(result));
        return result;
    }

    private void readCollections(Long tenantId, Summary summary) {
        List<ManufacturingCostCollection> collections = collectionMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCostCollection>()
                        .eq(ManufacturingCostCollection::getTenantId, tenantId)
                        .orderByAsc(ManufacturingCostCollection::getId));
        Map<String, ManufacturingCostCollection> recordedMaterials = new LinkedHashMap<>();
        for (ManufacturingCostCollection collection : collections) {
            boolean material = MATERIAL.equals(collection.getSourceType());
            if (material) {
                recordedMaterials.put(collection.getSourceActionId(), collection);
            }
            Treatment treatment = "COLLECTED".equals(collection.getStatus())
                    ? (material ? Treatment.MATERIAL : Treatment.COLLECTED) : Treatment.PENDING;
            summary.add(new Fact(collection.getWorkOrderId(), collection.getSourceType(), collection.getSourceActionId(),
                    collection.getBusinessDate(), collection.getPeriod(), collection.getAmount(), treatment));
        }
        for (ManufacturingMaterialAction action : materialMapper.selectList(new LambdaQueryWrapper<ManufacturingMaterialAction>()
                .eq(ManufacturingMaterialAction::getTenantId, tenantId)
                .orderByAsc(ManufacturingMaterialAction::getId))) {
            String source = "MAT:" + action.getSourceActionId();
            var recorded = recordedMaterials.get(source);
            boolean known = "APPLIED".equals(action.getStatus()) && action.getValue() != null
                    && action.getMovementId() != null;
            BigDecimal amount = known && "RETURN".equals(action.getActionType())
                    ? action.getValue().negate() : action.getValue();
            LocalDate date = action.getBusinessDate() == null ? null : action.getBusinessDate().toLocalDate();
            Treatment treatment = known ? Treatment.MATERIAL : Treatment.PENDING;
            if (recorded != null) {
                if (!action.getWorkOrderId().equals(recorded.getWorkOrderId())) {
                    treatment = Treatment.GAP;
                } else if ("COLLECTED".equals(recorded.getStatus())) {
                    if (known && amount.compareTo(recorded.getAmount()) == 0
                            && (date == null || recorded.getBusinessDate() == null || date.equals(recorded.getBusinessDate()))) {
                        continue;
                    }
                    treatment = Treatment.GAP;
                } else if (!known) {
                    continue;
                }
            }
            summary.add(new Fact(action.getWorkOrderId(), MATERIAL, source, date, null, amount, treatment));
        }
    }

    private void readAllocations(Long tenantId, Summary summary) {
        List<ManufacturingCostAllocation> allocations = allocationMapper.selectList(
                new LambdaQueryWrapper<ManufacturingCostAllocation>()
                        .eq(ManufacturingCostAllocation::getTenantId, tenantId)
                        .orderByAsc(ManufacturingCostAllocation::getId));
        Map<Long, ManufacturingCostAllocation> completionAllocations = new LinkedHashMap<>();
        for (ManufacturingCostAllocation allocation : allocations) {
            if (COMPLETION.equals(allocation.getAllocationType()) && allocation.getCompletionId() != null) {
                completionAllocations.put(allocation.getCompletionId(), allocation);
            } else {
                summary.add(allocationFact(allocation));
            }
        }
        for (ManufacturingCompletion completion : completionMapper.selectList(new LambdaQueryWrapper<ManufacturingCompletion>()
                .eq(ManufacturingCompletion::getTenantId, tenantId)
                .orderByAsc(ManufacturingCompletion::getId))) {
            var allocation = completionAllocations.remove(completion.getId());
            LocalDate date = completion.getBusinessDate();
            boolean matches = allocation == null || matchingCompletion(completion, allocation);
            if (date == null && matches && allocation != null) {
                date = allocation.getBusinessDate();
            }
            Treatment treatment = matches && "RECEIVED".equals(completion.getStatus()) && completion.getMovementId() != null
                    ? Treatment.ALLOCATED : Treatment.GAP;
            String verifiedPeriod = matches && allocation != null ? allocation.getPeriod() : null;
            summary.add(new Fact(completion.getWorkOrderId(), COMPLETION, completion.getSourceActionId(), date,
                    verifiedPeriod, completion.getValue(), treatment));
            if (!matches && !completion.getWorkOrderId().equals(allocation.getWorkOrderId())) {
                summary.add(allocationFact(allocation));
            }
        }
        completionAllocations.values().forEach(allocation -> summary.add(allocationFact(allocation)));
    }

    private boolean matchingCompletion(ManufacturingCompletion completion, ManufacturingCostAllocation allocation) {
        return completion.getWorkOrderId().equals(allocation.getWorkOrderId())
                && "POSTED".equals(allocation.getStatus())
                && ("ALLOC:" + completion.getSourceActionId()).equals(allocation.getSourceActionId())
                && completion.getValue().compareTo(allocation.getAllocatedAmount()) == 0
                && (completion.getBusinessDate() == null || allocation.getBusinessDate() == null
                    || completion.getBusinessDate().equals(allocation.getBusinessDate()));
    }

    private Fact allocationFact(ManufacturingCostAllocation allocation) {
        Treatment treatment = Treatment.GAP;
        if ("SCRAP".equals(allocation.getAllocationType())) {
            if ("PENDING".equals(allocation.getStatus())) {
                treatment = Treatment.PENDING;
            } else if ("POSTED".equals(allocation.getStatus())
                    && (allocation.getVoucherId() != null || allocation.getAllocatedAmount().signum() == 0)) {
                treatment = Treatment.ALLOCATED;
            }
        }
        return new Fact(allocation.getWorkOrderId(), allocation.getAllocationType(), allocation.getSourceActionId(),
                allocation.getBusinessDate(), allocation.getPeriod(), allocation.getAllocatedAmount(), treatment);
    }

    private String watermark(WipSummaryView view) {
        try {
            byte[] facts = objectMapper.writeValueAsBytes(List.of(view.getBasis(), view.getTenantId(),
                    view.getLegalEntityCode(), view.getPeriod(), view.getAsOfDate(), view.getSourceGapCount(),
                    view.getSources()));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(facts));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法计算在制来源水位", exception);
        }
    }

    private enum Treatment { MATERIAL, COLLECTED, ALLOCATED, PENDING, GAP }

    private enum Placement { AS_OF, LATER, UNKNOWN }

    private record Fact(Long orderId, String kind, String source, LocalDate date, String period,
                        BigDecimal amount, Treatment treatment) { }

    private static final class Amounts {
        private BigDecimal material = ZERO;
        private BigDecimal collected = ZERO;
        private BigDecimal allocated = ZERO;
        private int pending;
    }

    private static final class Summary {
        private final String legalEntity;
        private final YearMonth month;
        private final LocalDate cutoff;
        private final Map<Long, ManufacturingWorkOrder> orders;
        private final List<WipSource> sources = new ArrayList<>();
        private final Map<Long, Amounts> byOrder = new LinkedHashMap<>();
        private int sourceGaps;

        private Summary(String legalEntity, YearMonth month, LocalDate cutoff, Map<Long, ManufacturingWorkOrder> orders) {
            this.legalEntity = legalEntity;
            this.month = month;
            this.cutoff = cutoff;
            this.orders = orders;
        }

        private void add(Fact fact) {
            ManufacturingWorkOrder order = orders.get(fact.orderId());
            String entity = order == null ? null : order.getLegalEntityCode();
            if (entity != null && !entity.isBlank() && !legalEntity.equals(entity)) {
                return;
            }
            Placement when = placement(fact);
            if (when == Placement.LATER) {
                return;
            }
            if (entity == null || entity.isBlank()) {
                sourceGaps++;
                return;
            }
            boolean missing = fact.source() == null || fact.source().isBlank() || when == Placement.UNKNOWN
                    || (fact.amount() == null && fact.treatment() != Treatment.PENDING);
            Treatment treatment = missing ? Treatment.GAP : fact.treatment();
            var totals = byOrder.computeIfAbsent(order.getId(), id -> new Amounts());
            switch (treatment) {
                case MATERIAL -> {
                    totals.collected = totals.collected.add(fact.amount());
                    if (isCurrentMonth(fact)) {
                        totals.material = totals.material.add(fact.amount());
                    }
                }
                case COLLECTED -> totals.collected = totals.collected.add(fact.amount());
                case ALLOCATED -> totals.allocated = totals.allocated.add(fact.amount());
                case PENDING -> totals.pending++;
                case GAP -> {
                    sourceGaps++;
                    if (fact.treatment() == Treatment.PENDING) {
                        totals.pending++;
                    }
                }
            }
            sources.add(new WipSource(order.getId(), fact.kind(), fact.source(), Objects.toString(fact.date(), null),
                    fact.period(), treatment.name(), fact.amount() == null ? null : fact.amount().toPlainString()));
        }

        private Placement placement(Fact fact) {
            YearMonth declared = fact.period() != null && fact.period().matches(PERIOD_FORMAT)
                    ? YearMonth.parse(fact.period()) : null;
            if (fact.date() != null) {
                YearMonth observed = YearMonth.from(fact.date());
                if (fact.period() != null && !observed.equals(declared)) {
                    return fact.date().isAfter(cutoff) && declared != null && declared.isAfter(month)
                            ? Placement.LATER : Placement.UNKNOWN;
                }
                return fact.date().isAfter(cutoff) ? Placement.LATER : Placement.AS_OF;
            }
            if (declared == null) {
                return Placement.UNKNOWN;
            }
            if (declared.isAfter(month)) {
                return Placement.LATER;
            }
            return declared.isBefore(month) || cutoff.equals(month.atEndOfMonth())
                    ? Placement.AS_OF : Placement.UNKNOWN;
        }

        private boolean isCurrentMonth(Fact fact) {
            return fact.date() == null ? month.toString().equals(fact.period()) : month.equals(YearMonth.from(fact.date()));
        }

        private WipSummaryView view(Long tenantId) {
            List<WipLine> lines = new ArrayList<>();
            var totals = new Amounts();
            byOrder.forEach((id, amount) -> {
                var order = orders.get(id);
                var line = new WipLine();
                line.setWorkOrderId(id);
                line.setWorkOrderNo(order.getWorkOrderNo());
                line.setStatus(order.getStatus());
                line.setIssuedMaterialCost(amount.material.toPlainString());
                line.setCollectedCost(amount.collected.toPlainString());
                line.setAllocatedCost(amount.allocated.toPlainString());
                line.setEndingWip(amount.collected.subtract(amount.allocated).toPlainString());
                line.setPendingCostCount(amount.pending);
                lines.add(line);
                totals.material = totals.material.add(amount.material);
                totals.collected = totals.collected.add(amount.collected);
                totals.allocated = totals.allocated.add(amount.allocated);
                totals.pending += amount.pending;
            });
            var view = new WipSummaryView();
            view.setTenantId(tenantId);
            view.setScope("LEGAL_ENTITY");
            view.setLegalEntityCode(legalEntity);
            view.setPeriod(month.toString());
            view.setAsOfDate(cutoff.toString());
            view.setBasis(BASIS);
            view.setGeneratedAt(LocalDateTime.now().format(DATE_TIME));
            view.setTotalMaterialCost(totals.material.toPlainString());
            view.setTotalCollectedCost(totals.collected.toPlainString());
            view.setTotalAllocatedCost(totals.allocated.toPlainString());
            view.setTotalEndingWip(totals.collected.subtract(totals.allocated).toPlainString());
            view.setPendingCostCount(totals.pending);
            view.setSourceGapCount(sourceGaps);
            view.setLines(lines);
            view.setSources(sources);
            return view;
        }
    }
}
