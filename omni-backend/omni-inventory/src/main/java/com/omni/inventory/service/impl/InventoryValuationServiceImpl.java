package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.inventory.dto.InventoryViews;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvStocktake;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvStocktakeMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryValuationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 库存估值实现（C-11）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InventoryValuationServiceImpl implements InventoryValuationService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Position EMPTY = new Position(ZERO, ZERO, ZERO, ZERO);

    private final InvWarehouseMapper warehouseMapper;
    private final InvStockBalanceMapper balanceMapper;
    private final InvStockMovementMapper movementMapper;
    private final InvStocktakeMapper stocktakeMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public InventoryViews.ValuationVO valuation(
            Long tenantId, String warehouseCode, LocalDate asOfDate) {
        InvWarehouse warehouse = warehouseMapper.selectOne(
                new LambdaQueryWrapper<InvWarehouse>()
                        .eq(InvWarehouse::getTenantId, tenantId)
                        .eq(InvWarehouse::getWarehouseCode, warehouseCode)
                        .eq(InvWarehouse::getStatus, 1)
                        .last("LIMIT 1"));
        if (warehouse == null) {
            throw new BusinessException(404, "仓库不存在或已停用");
        }
        List<InvStockBalance> balances = balanceMapper.selectList(
                new LambdaQueryWrapper<InvStockBalance>()
                        .eq(InvStockBalance::getTenantId, tenantId)
                        .eq(InvStockBalance::getWarehouseId, warehouse.getId())
                        .eq(InvStockBalance::getLegalEntityCode, warehouse.getLegalEntityCode())
                        .orderByAsc(InvStockBalance::getSkuCode));
        LocalDate today = LocalDate.now();
        LocalDate requested = asOfDate == null ? today : asOfDate;
        if (!requested.isBefore(today)) {
            List<SkuPosition> lines = balances.stream()
                    .map(balance -> new SkuPosition(balance.getSkuCode(), Position.fromBalance(balance),
                            balance.getReservedQty(), balance.getAvgCost()))
                    .toList();
            return view(warehouse, requested, today, "BALANCE", lines, Set.of());
        }
        return historicalView(tenantId, warehouse, requested, balances);
    }

    private InventoryViews.ValuationVO historicalView(
            Long tenantId, InvWarehouse warehouse, LocalDate date, List<InvStockBalance> balances) {
        List<InvStockMovement> movements = movementMapper.selectList(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getWarehouseId, warehouse.getId())
                .eq(InvStockMovement::getLegalEntityCode, warehouse.getLegalEntityCode())
                .eq(InvStockMovement::getMovementStatus, "POSTED")
                .orderByAsc(InvStockMovement::getBusinessDate, InvStockMovement::getId));
        Map<Long, InvStocktake> adjustments = adjustmentSources(tenantId, warehouse, movements);
        Map<String, Position> asOf = new TreeMap<>();
        Map<String, LocalDate> lastBusinessDay = new HashMap<>();
        Map<String, Position> replayed = new HashMap<>();
        Set<String> incomplete = new TreeSet<>();
        for (InvStockMovement movement : movements) {
            String sku = movement.getSkuCode();
            Position change = delta(movement, adjustments.get(movement.getId()));
            if (movement.getBusinessDate() == null || change == null) {
                incomplete.add(sku);
                continue;
            }
            replayed.merge(sku, change, Position::add);
            LocalDate businessDay = movement.getBusinessDate().toLocalDate();
            if (!businessDay.isAfter(date)) {
                // 部分来源只提供业务日期，历史数量完整性以每个业务日结束时的余额为依据。
                LocalDate previousDay = lastBusinessDay.put(sku, businessDay);
                if (previousDay != null && !previousDay.equals(businessDay) && asOf.get(sku).hasNegativeQuantity()) {
                    incomplete.add(sku);
                }
                asOf.merge(sku, change, Position::add);
            }
        }
        asOf.forEach((sku, position) -> {
            if (position.hasNegativeQuantity()) {
                incomplete.add(sku);
            }
        });
        for (InvStockBalance balance : balances) {
            Position reconstructed = replayed.remove(balance.getSkuCode());
            if (!Position.fromBalance(balance).sameAs(reconstructed == null ? EMPTY : reconstructed)) {
                incomplete.add(balance.getSkuCode());
            }
        }
        replayed.forEach((sku, position) -> {
            if (!position.sameAs(EMPTY)) {
                incomplete.add(sku);
            }
        });
        if (!incomplete.isEmpty()) {
            log.warn("历史库存估值流水不完整，存在无法核对的库存品项，数量={}", incomplete.size());
        }
        List<SkuPosition> lines = asOf.entrySet().stream()
                .map(entry -> new SkuPosition(entry.getKey(), entry.getValue(), null, entry.getValue().averageCost()))
                .toList();
        return view(warehouse, date, date,
                "MOVEMENT_RECOMPUTE(含 ADJUST/TRANSFER 的库存事实，财务过账另行核对)", lines, incomplete);
    }

    private Map<Long, InvStocktake> adjustmentSources(
            Long tenantId, InvWarehouse warehouse, List<InvStockMovement> movements) {
        Set<String> documents = new TreeSet<>();
        for (InvStockMovement movement : movements) {
            if ("ADJUST".equals(movement.getMovementType()) && movement.getSourceDocumentId() != null) {
                documents.add(movement.getSourceDocumentId());
            }
        }
        if (documents.isEmpty()) {
            return Map.of();
        }
        Map<Long, InvStocktake> sources = new HashMap<>();
        Map<String, InvStocktake> legacy = new HashMap<>();
        Set<String> ambiguous = new TreeSet<>();
        for (InvStocktake stocktake : stocktakeMapper.selectList(new LambdaQueryWrapper<InvStocktake>()
                .eq(InvStocktake::getTenantId, tenantId)
                .eq(InvStocktake::getWarehouseId, warehouse.getId())
                .eq(InvStocktake::getLegalEntityCode, warehouse.getLegalEntityCode())
                .eq(InvStocktake::getStatus, "APPROVED")
                .in(InvStocktake::getSourceDocumentId, documents))) {
            if (stocktake.getMovementId() != null) {
                sources.put(stocktake.getMovementId(), stocktake);
            } else if (stocktake.getConfirmationActionId() == null
                    && legacy.putIfAbsent(stocktake.getSourceDocumentId(), stocktake) != null) {
                ambiguous.add(stocktake.getSourceDocumentId());
            }
        }
        ambiguous.forEach(legacy::remove);
        for (InvStockMovement movement : movements) {
            if ("ADJUST".equals(movement.getMovementType())) {
                InvStocktake prior = legacy.get(movement.getSourceDocumentId());
                if (prior != null) {
                    sources.putIfAbsent(movement.getId(), prior);
                }
            }
        }
        return sources;
    }

    private static Position delta(InvStockMovement movement, InvStocktake stocktake) {
        BigDecimal quantity = movement.getQuantity();
        BigDecimal amount = movement.getValue();
        if (quantity == null || quantity.signum() <= 0 || movement.getMovementType() == null) {
            return null;
        }
        return switch (movement.getMovementType()) {
            case "RECEIPT_PENDING" -> new Position(ZERO, quantity, ZERO, ZERO);
            case "RECEIPT_REJECTED" -> new Position(ZERO, ZERO, quantity, ZERO);
            case "REJECT" -> new Position(ZERO, quantity.negate(), quantity, ZERO);
            case "RELEASE" -> validAmount(amount) ? new Position(quantity, quantity.negate(), ZERO, amount) : null;
            case "OPENING", "RECEIPT_AVAILABLE", "RETURN_IN", "FG_RECEIPT", "PROD_RETURN", "TRANSFER_IN" ->
                    validAmount(amount) ? new Position(quantity, ZERO, ZERO, amount) : null;
            case "ISSUE", "PROD_ISSUE", "RETURN_OUT", "TRANSFER_OUT" ->
                    validAmount(amount) ? new Position(quantity.negate(), ZERO, ZERO, amount.negate()) : null;
            case "ADJUST" -> adjustment(movement, stocktake);
            default -> null;
        };
    }

    private static Position adjustment(InvStockMovement movement, InvStocktake source) {
        if (source == null || !"STOCKTAKE".equals(movement.getSourceDomain())
                || !movement.getSkuCode().equals(source.getSkuCode()) || source.getDifferenceQty() == null
                || !source.getSourceDocumentId().equals(movement.getSourceDocumentId())
                || source.getMovementId() != null && !source.getId().toString().equals(movement.getSourceLineId())
                || source.getDifferenceQty().abs().compareTo(movement.getQuantity()) != 0
                || !validAmount(movement.getValue())) {
            return null;
        }
        BigDecimal amount = source.getDifferenceQty().signum() > 0
                ? movement.getValue() : movement.getValue().negate();
        return new Position(source.getDifferenceQty(), ZERO, ZERO, amount);
    }

    private static boolean validAmount(BigDecimal amount) {
        return amount != null && amount.signum() >= 0;
    }

    private static InventoryViews.ValuationVO view(
            InvWarehouse warehouse, LocalDate requested, LocalDate effective, String basis,
            List<SkuPosition> lines, Set<String> incomplete) {
        Position total = lines.stream().map(SkuPosition::position).reduce(EMPTY, Position::add);
        return InventoryViews.ValuationVO.builder()
                .warehouseCode(warehouse.getWarehouseCode())
                .legalEntityCode(warehouse.getLegalEntityCode())
                .asOfDate(requested.toString())
                .effectiveAsOfDate(effective.toString())
                .valuationComplete(incomplete.isEmpty())
                .incompleteSkuCodes(List.copyOf(incomplete))
                .totalQty(total.available().add(total.pending()).add(total.rejected())
                        .setScale(6, RoundingMode.HALF_UP).toPlainString())
                .pendingQty(total.pending().setScale(6, RoundingMode.HALF_UP).toPlainString())
                .totalValue(total.value().setScale(2, RoundingMode.HALF_UP).toPlainString())
                .basis(basis)
                .lines(lines.stream().map(line -> InventoryViews.BalanceVO.builder()
                        .warehouseCode(warehouse.getWarehouseCode())
                        .skuCode(line.sku())
                        .pendingQty(line.position().pending().toPlainString())
                        .availableQty(line.position().available().toPlainString())
                        .rejectedQty(line.position().rejected().toPlainString())
                        .reservedQty(line.reserved() == null ? null : line.reserved().toPlainString())
                        .value(line.position().value().toPlainString())
                        .avgCost(line.averageCost().toPlainString())
                        .build()).toList())
                .build();
    }

    private record SkuPosition(String sku, Position position, BigDecimal reserved, BigDecimal averageCost) {
    }

    private record Position(BigDecimal available, BigDecimal pending, BigDecimal rejected, BigDecimal value) {
        private static Position fromBalance(InvStockBalance balance) {
            return new Position(balance.getAvailableQty(), balance.getPendingQty(),
                    balance.getRejectedQty(), balance.getValue());
        }

        private Position add(Position other) {
            return new Position(available.add(other.available), pending.add(other.pending),
                    rejected.add(other.rejected), value.add(other.value));
        }

        private boolean sameAs(Position other) {
            return available.compareTo(other.available) == 0
                    && pending.compareTo(other.pending) == 0
                    && rejected.compareTo(other.rejected) == 0
                    && value.compareTo(other.value) == 0;
        }

        private boolean hasNegativeQuantity() {
            return available.signum() < 0 || pending.signum() < 0 || rejected.signum() < 0;
        }

        private BigDecimal averageCost() {
            return available.signum() == 0 ? ZERO : value.divide(available, 6, RoundingMode.HALF_UP);
        }
    }
}
