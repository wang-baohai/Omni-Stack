package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.inventory.dto.InventoryOperationViews;
import com.omni.inventory.dto.InventoryRequests;
import com.omni.inventory.dto.InventoryViews;
import com.omni.inventory.entity.InvBatch;
import com.omni.inventory.entity.InvProductionAllocation;
import com.omni.inventory.entity.InvReservation;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvStocktake;
import com.omni.inventory.entity.InvTransfer;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvBatchMapper;
import com.omni.inventory.mapper.InvProductionAllocationMapper;
import com.omni.inventory.mapper.InvReservationMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvStocktakeMapper;
import com.omni.inventory.mapper.InvTransferMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryIssueValuation;
import com.omni.inventory.service.InventoryOperationsService;
import com.omni.inventory.service.InventoryStockMovementPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 库存预留、出库、盘点与调拨服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryOperationsServiceImpl implements InventoryOperationsService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InvWarehouseMapper warehouseMapper;
    private final InvStockBalanceMapper balanceMapper;
    private final InvStockMovementMapper movementMapper;
    private final InvReservationMapper reservationMapper;
    private final InvStocktakeMapper stocktakeMapper;
    private final InvTransferMapper transferMapper;
    private final InvBatchMapper batchMapper;
    private final InvProductionAllocationMapper allocationMapper;
    private final InventoryStockMovementPublisher movementPublisher;
    private final InventoryIssueValuation issueValuation;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public InventoryOperationViews.ReservationVO reserve(Long tenantId, InventoryRequests.ReserveRequest request) {
        BigDecimal quantity = positive(request.getQuantity(), "预留数量");
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        InvReservation existing = reservationMapper.selectOne(new LambdaQueryWrapper<InvReservation>()
                .eq(InvReservation::getTenantId, tenantId)
                .eq(InvReservation::getSourceActionId, request.getSourceActionId())
                .last("LIMIT 1"));
        if (existing != null) {
            if (!warehouse.getId().equals(existing.getWarehouseId()) || !request.getSkuCode().equals(existing.getSkuCode())
                    || existing.getQuantity().compareTo(quantity) != 0) {
                throw new BusinessException(409, "相同预留动作 ID 绑定了不同库存范围或数量");
            }
            return toReservationVO(existing);
        }
        BigDecimal available = balance.getAvailableQty().subtract(balance.getReservedQty());
        if (available.compareTo(quantity) < 0) {
            throw new BusinessException(409, "可用库存不足，拒绝预留");
        }
        balance.setReservedQty(balance.getReservedQty().add(quantity));
        requireUpdated(balanceMapper.updateById(balance), "预留余额更新失败");
        InvReservation reservation = new InvReservation();
        reservation.setTenantId(tenantId);
        reservation.setLegalEntityCode(warehouse.getLegalEntityCode());
        reservation.setWarehouseId(warehouse.getId());
        reservation.setSkuCode(request.getSkuCode());
        reservation.setQuantity(quantity);
        reservation.setRemainingQuantity(quantity);
        reservation.setSourceDomain("SALES");
        reservation.setSourceActionId(request.getSourceActionId());
        reservation.setStatus("ACTIVE");
        reservation.setBusinessDate(parseDate(request.getBusinessDate()));
        try {
            reservationMapper.insert(reservation);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "预留动作已存在，请按原参数回查");
        }
        return toReservationVO(reservation);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public InventoryOperationViews.ReservationVO releaseReservation(Long tenantId, Long id) {
        InvReservation reservation = findReservation(tenantId, id);
        if (reservation == null) {
            throw new BusinessException(404, "预留不存在");
        }
        if (!"ACTIVE".equals(reservation.getStatus())) {
            return toReservationVO(reservation);
        }
        InvStockBalance balance = balanceMapper.selectForUpdate(
                tenantId, reservation.getLegalEntityCode(), reservation.getWarehouseId(), reservation.getSkuCode());
        reservation = findReservation(tenantId, id);
        if (!"ACTIVE".equals(reservation.getStatus())) {
            return toReservationVO(reservation);
        }
        BigDecimal amount = reservedRemaining(reservation);
        if (balance == null || balance.getReservedQty().compareTo(amount) < 0) {
            throw new BusinessException(409, "预留余额不足");
        }
        balance.setReservedQty(balance.getReservedQty().subtract(amount));
        requireUpdated(balanceMapper.updateById(balance), "预留释放失败");
        reservation.setStatus("RELEASED");
        reservation.setRemainingQuantity(BigDecimal.ZERO);
        requireUpdated(reservationMapper.updateById(reservation), "预留状态更新失败");
        return toReservationVO(reservation);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public InventoryOperationViews.IssueVO issue(Long tenantId, InventoryRequests.IssueRequest request) {
        BigDecimal quantity = positive(request.getQuantity(), "出库数量");
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        InvStockMovement existing = movementMapper.selectOne(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getSourceActionId, request.getSourceActionId()).last("LIMIT 1"));
        if (existing != null) {
            requireSalesIssueReplay(existing, warehouse, request, quantity);
            return toIssueVO(existing, List.of());
        }
        consumeSalesReservation(tenantId, warehouse, balance, request.getReservationId(), quantity);
        BigDecimal unitCost = balance.getAvgCost();
        BigDecimal cost = issueValuation.cost(balance, quantity, "SALES", request.getSourceActionId());
        balance.setAvailableQty(balance.getAvailableQty().subtract(quantity));
        balance.setValue(balance.getValue().subtract(cost).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "出库余额更新失败");
        InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(), "ISSUE",
                quantity, unitCost, cost, "SALES", request.getSourceActionId(),
                request.getSourceDocumentId(), request.getSourceActionId(), request.getBusinessDate());
        movement.setBatchNo(request.getBatchNo());
        movement.setReservationId(request.getReservationId());
        movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
        try {
            movementMapper.insert(movement);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "销售出库动作已存在，请按原参数回查");
        }
        movementPublisher.publish(movement);
        return toIssueVO(movement, List.of());
    }

    private void requireSalesIssueReplay(InvStockMovement original, InvWarehouse warehouse,
            InventoryRequests.IssueRequest request, BigDecimal quantity) {
        LocalDateTime requestedDate = parseDate(request.getBusinessDate());
        if (!"SALES".equals(original.getSourceDomain()) || !"ISSUE".equals(original.getMovementType())
                || !warehouse.getId().equals(original.getWarehouseId()) || !request.getSkuCode().equals(original.getSkuCode())
                || quantity.compareTo(original.getQuantity()) != 0
                || !Objects.equals(request.getSourceDocumentId(), original.getSourceDocumentId())
                || !Objects.equals(request.getBatchNo(), original.getBatchNo())
                || !Objects.equals(request.getReservationId(), original.getReservationId())
                || (requestedDate != null && !requestedDate.equals(original.getBusinessDate()))) {
            throw new BusinessException(409, "相同销售出库动作已绑定其他来源、数量或日期");
        }
    }

    private void consumeSalesReservation(Long tenantId, InvWarehouse warehouse, InvStockBalance balance,
                                         Long reservationId, BigDecimal quantity) {
        if (balance.getAvailableQty().compareTo(quantity) < 0) {
            throw new BusinessException(409, "可用库存不足，拒绝出库");
        }
        if (reservationId == null) {
            if (balance.getAvailableQty().subtract(balance.getReservedQty()).compareTo(quantity) < 0) {
                throw new BusinessException(409, "未预留可用库存不足，拒绝出库");
            }
            return;
        }
        InvReservation reservation = findReservation(tenantId, reservationId);
        if (reservation == null || !"ACTIVE".equals(reservation.getStatus())
                || !warehouse.getId().equals(reservation.getWarehouseId())
                || !balance.getSkuCode().equals(reservation.getSkuCode())
                || reservedRemaining(reservation).compareTo(quantity) < 0
                || balance.getReservedQty().compareTo(quantity) < 0) {
            throw new BusinessException(409, "当前仓库 SKU 的预留不存在或剩余数量不足");
        }
        BigDecimal remaining = reservedRemaining(reservation).subtract(quantity);
        balance.setReservedQty(balance.getReservedQty().subtract(quantity));
        reservation.setRemainingQuantity(remaining);
        reservation.setStatus(remaining.signum() == 0 ? "CONSUMED" : "ACTIVE");
        requireUpdated(reservationMapper.updateById(reservation), "预留余额更新失败");
    }

    private InvReservation findReservation(Long tenantId, Long id) {
        return reservationMapper.selectOne(new LambdaQueryWrapper<InvReservation>()
                .eq(InvReservation::getTenantId, tenantId).eq(InvReservation::getId, id).last("LIMIT 1"));
    }

    private BigDecimal reservedRemaining(InvReservation reservation) {
        if (!"ACTIVE".equals(reservation.getStatus())) {
            return BigDecimal.ZERO;
        }
        return reservation.getRemainingQuantity() == null ? reservation.getQuantity() : reservation.getRemainingQuantity();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryOperationViews.ReturnVO customerReturn(
            Long tenantId, InventoryRequests.CustomerReturnRequest request) {
        BigDecimal quantity = positive(request.getQuantity(), "销退数量");
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        InvStockMovement existing = movementMapper.selectOne(
                new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, tenantId)
                        .eq(InvStockMovement::getSourceActionId, request.getSourceActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return toReturnVO(existing, request.getOriginalIssueActionId());
        }
        InvStockMovement original = movementMapper.selectOne(
                new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, tenantId)
                        .eq(InvStockMovement::getSourceActionId, request.getOriginalIssueActionId())
                        .eq(InvStockMovement::getMovementType, "ISSUE")
                        .last("LIMIT 1"));
        if (original == null || original.getUnitCost() == null) {
            throw new BusinessException(409, "原出库移动不存在，拒绝销退");
        }
        BigDecimal returned = movementMapper.selectList(
                        new LambdaQueryWrapper<InvStockMovement>()
                                .eq(InvStockMovement::getTenantId, tenantId)
                                .eq(InvStockMovement::getMovementType, "RETURN_IN")
                                .eq(InvStockMovement::getSourceLineId, original.getSourceActionId()))
                .stream().map(InvStockMovement::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (quantity.compareTo(original.getQuantity().subtract(returned)) > 0) {
            throw new BusinessException(409, "销退数量超过原出库可退上限");
        }
        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        BigDecimal unitCost = original.getUnitCost();
        BigDecimal value = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        balance.setAvailableQty(balance.getAvailableQty().add(quantity));
        balance.setValue(balance.getValue().add(value).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "销退余额更新失败");
        InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(),
                "RETURN_IN", quantity, unitCost, value, "SALES", request.getSourceActionId(),
                request.getSourceDocumentId(), original.getSourceActionId(),
                request.getBusinessDate());
        movementPublisher.referenceOriginal(movement, original);
        movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
        movementMapper.insert(movement);
        movementPublisher.publish(movement);
        return toReturnVO(movement, request.getOriginalIssueActionId());
    }

    private InventoryOperationViews.ReturnVO toReturnVO(
            InvStockMovement movement, String originalIssueActionId) {
        return InventoryOperationViews.ReturnVO.builder()
                .movementId(movement.getId())
                .skuCode(movement.getSkuCode())
                .quantity(movement.getQuantity().toPlainString())
                .unitCost(movement.getUnitCost() == null ? null
                        : movement.getUnitCost().toPlainString())
                .value(movement.getValue() == null ? null : movement.getValue().toPlainString())
                .originalIssueActionId(originalIssueActionId)
                .build();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public InventoryOperationViews.IssueVO productionIssue(
            Long tenantId, InventoryRequests.ProductionIssueRequest request) {
        BigDecimal quantity = productionQuantity(request.getQuantity(), "领料数量");
        String batchNo = specifiedBatch(request.getBatchNo());
        InvStockMovement existing = productionMovement(tenantId, request.getSourceActionId(), false);
        if (existing != null) {
            requireProductionReplay(existing, "PROD_ISSUE", request.getWarehouseCode(),
                    request.getSkuCode(), batchNo, quantity);
            return toIssueVO(existing, movementAllocations(existing));
        }
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        // 同一仓库 SKU 先锁余额，再读取可能刚提交的动作。
        existing = productionMovement(tenantId, request.getSourceActionId(), true);
        if (existing != null) {
            requireProductionReplay(existing, "PROD_ISSUE", request.getWarehouseCode(),
                    request.getSkuCode(), batchNo, quantity);
            return toIssueVO(existing, movementAllocations(existing));
        }
        if (balance.getAvailableQty().subtract(balance.getReservedQty()).compareTo(quantity) < 0) {
            throw new BusinessException(409, "可用库存不足，拒绝领料");
        }
        BigDecimal unitCost = balance.getAvgCost();
        BigDecimal cost = issueValuation.cost(balance, quantity, "MANUFACTURING", request.getSourceActionId());
        List<InvProductionAllocation> allocations = consumeBatches(
                tenantId, warehouse, request.getSkuCode(), batchNo, quantity, cost);
        balance.setAvailableQty(balance.getAvailableQty().subtract(quantity));
        balance.setValue(balance.getValue().subtract(cost).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "领料余额更新失败");
        InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(), "PROD_ISSUE",
                quantity, unitCost, cost, "MANUFACTURING", request.getSourceActionId(),
                request.getSourceDocumentId(), request.getSourceActionId(),
                request.getBusinessDate());
        movement.setBatchNo(batchNo);
        movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
        insertProductionMovement(movement);
        saveAllocations(movement, allocations);
        movementPublisher.publish(movement);
        return toIssueVO(movement, allocations);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public InventoryOperationViews.ReturnVO productionReturn(
            Long tenantId, InventoryRequests.ProductionReturnRequest request) {
        BigDecimal quantity = productionQuantity(request.getQuantity(), "退料数量");
        String batchNo = specifiedBatch(request.getBatchNo());
        InvStockMovement existing = productionMovement(tenantId, request.getSourceActionId(), false);
        if (existing != null) {
            return replayProductionReturn(existing, request, batchNo, quantity);
        }
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        existing = productionMovement(tenantId, request.getSourceActionId(), true);
        if (existing != null) {
            return replayProductionReturn(existing, request, batchNo, quantity);
        }
        InvStockMovement original = productionMovement(tenantId, request.getOriginalIssueActionId(), false);
        if (original == null || !"PROD_ISSUE".equals(original.getMovementType())
                || !"POSTED".equals(original.getMovementStatus()) || !"MANUFACTURING".equals(original.getSourceDomain())
                || original.getUnitCost() == null
                || !sameProductionStock(original, warehouse, request.getSkuCode())) {
            throw new BusinessException(409, "原领料移动、成本或库存范围无法核对，拒绝退料");
        }

        List<InvStockMovement> priorReturns = movementMapper.selectList(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getMovementType, "PROD_RETURN")
                .eq(InvStockMovement::getMovementStatus, "POSTED")
                .eq(InvStockMovement::getSourceDomain, "MANUFACTURING")
                .eq(InvStockMovement::getSourceLineId, original.getSourceActionId()));
        BigDecimal returned = priorReturns.stream().map(InvStockMovement::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (quantity.compareTo(original.getQuantity().subtract(returned)) > 0) {
            throw new BusinessException(409, "退料数量超过原领料可退上限");
        }
        if (priorReturns.stream().anyMatch(item -> !sameProductionStock(item, warehouse, request.getSkuCode()))) {
            throw new BusinessException(409, "原领料已有库存范围无法核对的退料");
        }

        BigDecimal unitCost = original.getUnitCost();
        BigDecimal value = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        List<InvProductionAllocation> allocations = restoreBatches(
                warehouse, original, priorReturns, returned, batchNo, quantity, value);
        balance.setAvailableQty(balance.getAvailableQty().add(quantity));
        balance.setValue(balance.getValue().add(value).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "退料余额更新失败");
        InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(),
                "PROD_RETURN", quantity, unitCost, value, "MANUFACTURING",
                request.getSourceActionId(), request.getSourceDocumentId(),
                original.getSourceActionId(), request.getBusinessDate());
        movement.setBatchNo(allocations.size() == 1 ? allocations.getFirst().getBatchNo() : batchNo);
        movementPublisher.referenceOriginal(movement, original);
        movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
        insertProductionMovement(movement);
        saveAllocations(movement, allocations);
        movementPublisher.publish(movement);
        return toProductionReturnVO(movement, allocations);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryOperationViews.ProductionReceiptVO productionReceipt(
            Long tenantId, InventoryRequests.ProductionReceiptRequest request) {
        InvStockMovement existing = movementMapper.selectOne(
                new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, tenantId)
                        .eq(InvStockMovement::getSourceActionId, request.getSourceActionId())
                        .eq(InvStockMovement::getMovementType, "FG_RECEIPT")
                        .last("LIMIT 1"));
        if (existing != null && request.getApprovedValue() == null) {
            return toProductionReceiptVO(existing);
        }
        BigDecimal quantity = positive(request.getQuantity(), "完工数量");
        BigDecimal unitCost;
        try {
            unitCost = new BigDecimal(request.getUnitCost());
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, "批准单位成本格式无效");
        }
        if (unitCost.signum() < 0) {
            throw new BusinessException(400, "批准单位成本不能为负");
        }
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        BigDecimal value = approvedReceiptValue(request, quantity, unitCost);
        if (existing != null) {
            if (!warehouse.getId().equals(existing.getWarehouseId()) || !request.getSkuCode().equals(existing.getSkuCode())
                    || !Objects.equals(request.getBatchNo(), existing.getBatchNo())
                    || !Objects.equals(Objects.toString(request.getSourceDocumentId(), ""), existing.getSourceDocumentId())
                    || !Objects.equals(parseDate(request.getBusinessDate()), existing.getBusinessDate())
                    || quantity.compareTo(existing.getQuantity()) != 0 || value.compareTo(existing.getValue()) != 0) {
                throw new BusinessException(409, "成品入库原动作与批准的数量、金额或来源不一致");
            }
            return toProductionReceiptVO(existing);
        }
        InvStockBalance balance = ensureBalance(tenantId, warehouse, request.getSkuCode());
        balance.setAvailableQty(balance.getAvailableQty().add(quantity));
        balance.setValue(balance.getValue().add(value).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "成品入库余额更新失败");
        upsertFinishedBatch(tenantId, warehouse, request.getSkuCode(),
                request.getBatchNo(), quantity, unitCost, value, request.getSourceActionId());
        InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(),
                "FG_RECEIPT", quantity, unitCost, value, "MANUFACTURING",
                request.getSourceActionId(), request.getSourceDocumentId(),
                request.getSourceActionId(), request.getBusinessDate());
        movement.setBatchNo(request.getBatchNo());
        movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
        movementMapper.insert(movement);
        movementPublisher.publish(movement);
        return toProductionReceiptVO(movement);
    }

    private BigDecimal approvedReceiptValue(InventoryRequests.ProductionReceiptRequest request, BigDecimal quantity,
                                            BigDecimal unitCost) {
        if (request.getApprovedValue() == null) {
            return quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        }
        if (parseDate(request.getBusinessDate()) == null || request.getSourceDocumentId() == null
                || request.getSourceDocumentId().isBlank()) {
            throw new BusinessException(400, "批准的成品入库需要有效业务日期及工单来源");
        }
        BigDecimal amount = new BigDecimal(request.getApprovedValue()).setScale(2, RoundingMode.UNNECESSARY);
        if (amount.signum() < 0 || amount.divide(quantity, 6, RoundingMode.HALF_UP).compareTo(unitCost) != 0) {
            throw new BusinessException(400, "批准入库金额与单位成本不符");
        }
        return amount;
    }

    private List<InvProductionAllocation> consumeBatches(Long tenantId, InvWarehouse warehouse,
                                                         String skuCode, String batchNo,
                                                         BigDecimal quantity, BigDecimal value) {
        List<InvBatch> batches = batchMapper.lockProductionBatches(
                tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode, batchNo, null);
        if (batches.isEmpty() && batchNo == null) {
            return List.of(allocation(null, quantity, value, null));
        }

        LocalDate issueDate = LocalDate.now();
        List<InvBatch> eligible = batches.stream()
                .filter(batch -> "ACTIVE".equals(batch.getStatus()) && usableBatch(batch, issueDate)
                        && batch.getQuantity().signum() > 0)
                .toList();
        BigDecimal eligibleQuantity = eligible.stream().map(InvBatch::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (eligibleQuantity.compareTo(quantity) < 0) {
            throw new BusinessException(409, batchNo == null
                    ? "可用批次数量不足，拒绝领料" : "指定批次不可用或数量不足，拒绝领料");
        }
        if (batchNo == null && eligible.stream().anyMatch(batch -> batch.getCreateTime() == null)) {
            throw new BusinessException(409, "可用批次缺少原入库时间，无法按先进先出领料");
        }

        List<InvBatch> ordered = batchNo == null
                ? eligible.stream().sorted(Comparator.comparing(InvBatch::getCreateTime)
                        .thenComparing(InvBatch::getId)).toList()
                : eligible;
        List<InvProductionAllocation> allocations = new ArrayList<>();
        BigDecimal allocatedQuantity = BigDecimal.ZERO;
        BigDecimal allocatedValue = BigDecimal.ZERO;
        for (InvBatch batch : ordered) {
            BigDecimal take = batch.getQuantity().min(quantity.subtract(allocatedQuantity));
            BigDecimal batchValue = prorate(batch.getValue(), take, batch.getQuantity());
            allocatedQuantity = allocatedQuantity.add(take);
            BigDecimal cumulativeValue = prorate(value, allocatedQuantity, quantity);
            allocations.add(allocation(batch, take, cumulativeValue.subtract(allocatedValue), batchValue));
            allocatedValue = cumulativeValue;
            batch.setQuantity(batch.getQuantity().subtract(take));
            batch.setValue(batch.getValue().subtract(batchValue));
            if (batch.getQuantity().signum() == 0) {
                batch.setStatus("CONSUMED");
            }
            requireUpdated(batchMapper.updateById(batch), "领料批次已变更，无法扣减");
            if (allocatedQuantity.compareTo(quantity) == 0) {
                break;
            }
        }
        return allocations;
    }

    private boolean usableBatch(InvBatch batch, LocalDate date) {
        return "AVAILABLE".equals(batch.getQualityStatus())
                && (batch.getExpiryDate() == null || !batch.getExpiryDate().isBefore(date));
    }

    private LambdaQueryWrapper<InvBatch> productionBatchScope(Long tenantId, InvWarehouse warehouse, String skuCode) {
        return new LambdaQueryWrapper<InvBatch>()
                .eq(InvBatch::getTenantId, tenantId)
                .eq(InvBatch::getLegalEntityCode, warehouse.getLegalEntityCode())
                .eq(InvBatch::getWarehouseId, warehouse.getId())
                .eq(InvBatch::getSkuCode, skuCode)
                .eq(InvBatch::getDeleted, 0);
    }

    private BigDecimal prorate(BigDecimal value, BigDecimal part, BigDecimal total) {
        return part.compareTo(total) == 0 ? value : value.multiply(part).divide(total, 2, RoundingMode.HALF_UP);
    }

    private InvProductionAllocation allocation(InvBatch batch, BigDecimal quantity,
                                               BigDecimal value, BigDecimal batchValue) {
        InvProductionAllocation allocation = new InvProductionAllocation();
        allocation.setQuantity(quantity);
        allocation.setValue(value);
        allocation.setBatchValue(batchValue);
        if (batch != null) {
            allocation.setBatchId(batch.getId());
            allocation.setBatchNo(batch.getBatchNo());
            allocation.setBatchSourceActionId(batch.getSourceActionId());
        }
        return allocation;
    }

    private void insertProductionMovement(InvStockMovement movement) {
        try {
            requireUpdated(movementMapper.insert(movement), "生产库存移动未保存");
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "库存动作 ID 已用于其他移动");
        }
    }

    private void saveAllocations(InvStockMovement movement, List<InvProductionAllocation> allocations) {
        int line = 0;
        for (InvProductionAllocation allocation : allocations) {
            allocation.setTenantId(movement.getTenantId());
            allocation.setMovementId(movement.getId());
            allocation.setLineNo(++line);
            requireUpdated(allocationMapper.insert(allocation), "生产移动的实际分摊未保存");
        }
    }

    private List<InvProductionAllocation> movementAllocations(InvStockMovement movement) {
        return allocationMapper.selectList(new LambdaQueryWrapper<InvProductionAllocation>()
                .eq(InvProductionAllocation::getTenantId, movement.getTenantId())
                .eq(InvProductionAllocation::getMovementId, movement.getId())
                .orderByAsc(InvProductionAllocation::getLineNo));
    }

    private InvStockMovement productionMovement(Long tenantId, String actionId, boolean lock) {
        return movementMapper.selectOne(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getSourceActionId, actionId)
                .last(lock, "FOR UPDATE"));
    }

    private void requireProductionReplay(InvStockMovement movement, String type, String warehouseCode,
                                         String skuCode, String batchNo, BigDecimal quantity) {
        String originalWarehouse = movement.getWarehouseCode();
        if (originalWarehouse == null) {
            InvWarehouse warehouse = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                    .eq(InvWarehouse::getTenantId, movement.getTenantId())
                    .eq(InvWarehouse::getId, movement.getWarehouseId()));
            originalWarehouse = warehouse == null ? null : warehouse.getWarehouseCode();
        }
        if (!"MANUFACTURING".equals(movement.getSourceDomain()) || !"POSTED".equals(movement.getMovementStatus())
                || !type.equals(movement.getMovementType()) || !Objects.equals(originalWarehouse, warehouseCode)
                || !Objects.equals(movement.getSkuCode(), skuCode) || movement.getQuantity().compareTo(quantity) != 0
                || batchNo != null && !batchNo.equalsIgnoreCase(movement.getBatchNo())) {
            throw new BusinessException(409, "相同生产动作 ID 绑定了不同库存移动");
        }
    }

    private String specifiedBatch(String batchNo) {
        return batchNo == null || batchNo.isBlank() ? null : batchNo;
    }

    private BigDecimal productionQuantity(String value, String label) {
        BigDecimal quantity = positive(value, label).stripTrailingZeros();
        if (quantity.scale() > 6 || (long) quantity.precision() - quantity.scale() > 13) {
            throw new BusinessException(400, label + "最多支持 13 位整数和 6 位小数");
        }
        return quantity.setScale(6);
    }

    private List<InvProductionAllocation> restoreBatches(
            InvWarehouse warehouse, InvStockMovement original, List<InvStockMovement> priorReturns,
            BigDecimal returnedQuantity, String batchNo, BigDecimal quantity, BigDecimal value) {
        List<InvProductionAllocation> issued = movementAllocations(original);
        if (issued.isEmpty()) {
            return List.of(restoreLegacyBatch(warehouse, original, priorReturns, batchNo, quantity, value));
        }
        Set<Long> issueAllocationIds = issued.stream().map(InvProductionAllocation::getId).collect(Collectors.toSet());
        Map<Long, List<InvProductionAllocation>> previous = previousReturnAllocations(
                original.getTenantId(), priorReturns, returnedQuantity, issueAllocationIds);
        List<InvProductionAllocation> candidates = issued.stream()
                .filter(part -> batchNo == null || batchNo.equalsIgnoreCase(part.getBatchNo())).toList();
        List<Long> batchIds = candidates.stream().map(InvProductionAllocation::getBatchId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, InvBatch> batches = batchIds.isEmpty() ? Map.of() : batchMapper.lockProductionBatches(
                        original.getTenantId(), warehouse.getLegalEntityCode(), warehouse.getId(),
                        original.getSkuCode(), null, batchIds)
                .stream().collect(Collectors.toMap(InvBatch::getId, Function.identity()));

        List<InvProductionAllocation> allocations = new ArrayList<>();
        BigDecimal allocatedQuantity = BigDecimal.ZERO;
        BigDecimal allocatedValue = BigDecimal.ZERO;
        for (InvProductionAllocation part : candidates) {
            List<InvProductionAllocation> prior = previous.getOrDefault(part.getId(), List.of());
            BigDecimal previousQuantity = prior.stream().map(InvProductionAllocation::getQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal take = part.getQuantity().subtract(previousQuantity)
                    .min(quantity.subtract(allocatedQuantity));
            if (take.signum() <= 0) {
                continue;
            }
            InvBatch batch = null;
            BigDecimal batchValue = null;
            if (part.getBatchId() != null) {
                batch = batches.get(part.getBatchId());
                if (batch == null || !Objects.equals(part.getBatchSourceActionId(), batch.getSourceActionId())
                        || !Objects.equals(part.getBatchNo(), batch.getBatchNo())) {
                    throw new BusinessException(409, "原领料分摊的库存批次无法核对");
                }
                BigDecimal previousValue = prior.stream().map(InvProductionAllocation::getBatchValue)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                batchValue = prorate(part.getBatchValue(), previousQuantity.add(take), part.getQuantity())
                        .subtract(previousValue);
                restoreBatchBalance(batch, take, batchValue);
            }
            allocatedQuantity = allocatedQuantity.add(take);
            BigDecimal cumulativeValue = prorate(value, allocatedQuantity, quantity);
            InvProductionAllocation restored = allocation(batch, take, cumulativeValue.subtract(allocatedValue), batchValue);
            restored.setOriginalIssueAllocationId(part.getId());
            allocations.add(restored);
            allocatedValue = cumulativeValue;
            if (allocatedQuantity.compareTo(quantity) == 0) {
                return allocations;
            }
        }
        throw new BusinessException(409, batchNo == null
                ? "原领料分摊可退数量不足" : "指定批次未用于原领料或可退数量不足");
    }

    private Map<Long, List<InvProductionAllocation>> previousReturnAllocations(
            Long tenantId, List<InvStockMovement> priorReturns, BigDecimal returnedQuantity, Set<Long> issuedIds) {
        if (priorReturns.isEmpty()) {
            return Map.of();
        }
        List<InvProductionAllocation> previous = allocationMapper.selectList(new LambdaQueryWrapper<InvProductionAllocation>()
                .eq(InvProductionAllocation::getTenantId, tenantId)
                .in(InvProductionAllocation::getMovementId, priorReturns.stream().map(InvStockMovement::getId).toList()));
        BigDecimal allocated = previous.stream().map(InvProductionAllocation::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (allocated.compareTo(returnedQuantity) != 0
                || previous.stream().anyMatch(part -> !issuedIds.contains(part.getOriginalIssueAllocationId()))) {
            throw new BusinessException(409, "既有退料缺少可核对的原分摊引用，无法确定批次可退量");
        }
        return previous.stream().collect(Collectors.groupingBy(InvProductionAllocation::getOriginalIssueAllocationId));
    }

    private InvProductionAllocation restoreLegacyBatch(
            InvWarehouse warehouse, InvStockMovement original, List<InvStockMovement> priorReturns,
            String batchNo, BigDecimal quantity, BigDecimal value) {
        String originalBatchNo = specifiedBatch(original.getBatchNo());
        if (originalBatchNo == null || batchNo != null && !batchNo.equalsIgnoreCase(originalBatchNo)
                || priorReturns.stream().anyMatch(item -> !originalBatchNo.equalsIgnoreCase(item.getBatchNo()))) {
            throw new BusinessException(409, "历史领退料缺少可核对的原批次分摊");
        }
        InvBatch batch = batchMapper.selectOne(productionBatchScope(
                        original.getTenantId(), warehouse, original.getSkuCode())
                .eq(InvBatch::getBatchNo, originalBatchNo).last("FOR UPDATE"));
        if (batch == null || batch.getCreateTime() == null || original.getCreateTime() == null
                || batch.getCreateTime().isAfter(original.getCreateTime())) {
            throw new BusinessException(409, "无法用历史显式批次核对原领料");
        }
        // 旧领料只扣批次数量。恢复数量时沿用旧批次价值，财务金额按原动作成本计算。
        BigDecimal batchValue = BigDecimal.ZERO.setScale(2);
        restoreBatchBalance(batch, quantity, batchValue);
        return allocation(batch, quantity, value, batchValue);
    }

    private void restoreBatchBalance(InvBatch batch, BigDecimal quantity, BigDecimal value) {
        if (!usableBatch(batch, LocalDate.now())
                || !("ACTIVE".equals(batch.getStatus()) || "CONSUMED".equals(batch.getStatus()))
                || value.signum() < 0) {
            throw new BusinessException(409, "原批次不可退回可用库存或价值快照不一致");
        }
        batch.setQuantity(batch.getQuantity().add(quantity));
        batch.setValue(batch.getValue().add(value));
        if ("CONSUMED".equals(batch.getStatus())) {
            batch.setStatus("ACTIVE");
        }
        requireUpdated(batchMapper.updateById(batch), "原批次已变更，无法退料");
    }

    private boolean sameProductionStock(InvStockMovement movement, InvWarehouse warehouse, String skuCode) {
        return Objects.equals(movement.getWarehouseId(), warehouse.getId())
                && Objects.equals(movement.getLegalEntityCode(), warehouse.getLegalEntityCode())
                && Objects.equals(movement.getSkuCode(), skuCode);
    }

    private InventoryOperationViews.ReturnVO replayProductionReturn(
            InvStockMovement movement, InventoryRequests.ProductionReturnRequest request, String batchNo, BigDecimal quantity) {
        requireProductionReplay(movement, "PROD_RETURN", request.getWarehouseCode(),
                request.getSkuCode(), batchNo, quantity);
        if (!Objects.equals(originalIssueAction(movement), request.getOriginalIssueActionId())) {
            throw new BusinessException(409, "相同退料动作 ID 绑定了不同原领料动作");
        }
        return toProductionReturnVO(movement, movementAllocations(movement));
    }

    private InventoryOperationViews.ReturnVO toProductionReturnVO(
            InvStockMovement movement, List<InvProductionAllocation> allocations) {
        InventoryOperationViews.ReturnVO view = toReturnVO(movement, originalIssueAction(movement));
        view.setBatchAllocations(allocationViews(allocations));
        return view;
    }

    private String originalIssueAction(InvStockMovement movement) {
        return movement.getReversalOfSourceActionId() == null
                ? movement.getSourceLineId() : movement.getReversalOfSourceActionId();
    }

    private void upsertFinishedBatch(Long tenantId, InvWarehouse warehouse, String skuCode,
                                     String batchNo, BigDecimal quantity, BigDecimal unitCost,
                                     BigDecimal value, String sourceActionId) {
        InvBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<InvBatch>()
                .eq(InvBatch::getTenantId, tenantId)
                .eq(InvBatch::getWarehouseId, warehouse.getId())
                .eq(InvBatch::getSkuCode, skuCode)
                .eq(InvBatch::getBatchNo, batchNo)
                .last("LIMIT 1"));
        if (batch != null) {
            batch.setQuantity(batch.getQuantity().add(quantity));
            batch.setValue(batch.getValue().add(value).setScale(2, RoundingMode.HALF_UP));
            if ("CONSUMED".equals(batch.getStatus())) {
                batch.setStatus("ACTIVE");
            }
            batchMapper.updateById(batch);
            return;
        }
        InvBatch created = new InvBatch();
        created.setTenantId(tenantId);
        created.setLegalEntityCode(warehouse.getLegalEntityCode());
        created.setWarehouseId(warehouse.getId());
        created.setSkuCode(skuCode);
        created.setBatchNo(batchNo);
        created.setQuantity(quantity);
        created.setValue(value);
        created.setQualityStatus("AVAILABLE");
        created.setSourceActionId(sourceActionId);
        created.setStatus("ACTIVE");
        created.setVersion(0);
        created.setDeleted(0);
        created.setCreateBy("manufacturing");
        created.setUpdateBy("manufacturing");
        batchMapper.insert(created);
    }

    private InventoryOperationViews.IssueVO toIssueVO(InvStockMovement movement,
                                                     List<InvProductionAllocation> allocations) {
        return InventoryOperationViews.IssueVO.builder()
                .movementId(movement.getId())
                .skuCode(movement.getSkuCode())
                .quantity(movement.getQuantity().toPlainString())
                .unitCost(movement.getUnitCost() == null ? null
                        : movement.getUnitCost().toPlainString())
                .value(movement.getValue() == null ? null : movement.getValue().toPlainString())
                .batchAllocations(allocationViews(allocations))
                .build();
    }

    private List<InventoryOperationViews.BatchAllocationVO> allocationViews(List<InvProductionAllocation> allocations) {
        if (allocations.isEmpty()) {
            return null;
        }
        return allocations.stream().map(allocation -> new InventoryOperationViews.BatchAllocationVO(
                allocation.getId(), allocation.getBatchId() == null ? "UNBATCHED" : "BATCH",
                allocation.getBatchId(), allocation.getBatchNo(), allocation.getBatchSourceActionId(),
                allocation.getQuantity().toPlainString(), allocation.getValue().toPlainString(),
                allocation.getOriginalIssueAllocationId())).toList();
    }

    private InventoryOperationViews.ProductionReceiptVO toProductionReceiptVO(
            InvStockMovement movement) {
        return InventoryOperationViews.ProductionReceiptVO.builder()
                .movementId(movement.getId())
                .skuCode(movement.getSkuCode())
                .quantity(movement.getQuantity().toPlainString())
                .unitCost(movement.getUnitCost() == null ? null
                        : movement.getUnitCost().toPlainString())
                .value(movement.getValue() == null ? null : movement.getValue().toPlainString())
                .batchNo(movement.getBatchNo())
                .build();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryOperationViews.StocktakeVO stocktake(Long tenantId, InventoryRequests.StocktakeRequest request) {
        var actor = ServiceIdentityContext.require();
        if (!tenantId.equals(actor.tenantId())) {
            throw new BusinessException(403, "盘点确认与当前租户不一致");
        }
        BigDecimal actual = nonNegative(request.getActualQty(), "盘点数量").stripTrailingZeros();
        if (actual.scale() > 6 || (long) actual.precision() - actual.scale() > 13) {
            throw new BusinessException(400, "盘点数量最多支持 13 位整数和 6 位小数");
        }
        actual = actual.setScale(6);
        LocalDateTime confirmedAt = LocalDateTime.now().withNano(0);
        String inputDate = request.getBusinessDate();
        boolean dateSpecified = inputDate != null && !inputDate.isBlank();
        LocalDateTime businessDate = dateSpecified ? parseDate(inputDate.trim()) : confirmedAt;
        if (businessDate == null || businessDate.toLocalDate().isAfter(confirmedAt.toLocalDate())) {
            throw new BusinessException(400, "盘点业务日期无效或晚于确认日");
        }
        String documentId = request.getSourceDocumentId().trim();
        String reason = request.getReason().trim();
        String batchNo = specifiedBatch(request.getBatchNo());
        String defaultAction = documentId + ":ADJUST";
        String action = request.getConfirmationActionId() == null || request.getConfirmationActionId().isBlank()
                ? defaultAction : request.getConfirmationActionId().trim();
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        InvStocktake prior = findStocktake(tenantId, action, false);
        if (prior == null && action.equals(defaultAction)) {
            prior = historicalStocktake(tenantId, warehouse, request.getSkuCode(), documentId);
        }
        if (prior != null) {
            return replayStocktake(prior, warehouse, request.getSkuCode(), batchNo, documentId,
                    actual, reason, dateSpecified ? businessDate : null);
        }

        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        StocktakeSlice slice = stocktakeSlice(tenantId, warehouse, request.getSkuCode(), batchNo, balance);
        BigDecimal book = slice.bookQty();
        BigDecimal difference = actual.subtract(book);
        BigDecimal available = balance.getAvailableQty().add(difference);
        if (available.signum() < 0 || available.compareTo(balance.getReservedQty()) < 0) {
            throw new BusinessException(409, "盘点后可用数量低于已预留量，须先核对原预留");
        }
        BigDecimal unitCost = balance.getAvgCost();
        BigDecimal bookValue = balance.getValue();
        if (difference.signum() > 0 && unitCost.signum() <= 0) {
            throw new BusinessException(409, "盘盈缺少已核对的库存计价基础");
        }
        BigDecimal valueDelta = available.signum() == 0 && difference.signum() < 0 ? bookValue
                : difference.abs().multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        BigDecimal adjustedValue = difference.signum() < 0 ? bookValue.subtract(valueDelta) : bookValue.add(valueDelta);
        if (adjustedValue.signum() < 0 || adjustedValue.precision() > 19 || available.precision() > 19) {
            throw new BusinessException(409, "盘点数量或价值超出可确认范围");
        }

        InvStocktake stocktake = new InvStocktake();
        stocktake.setTenantId(tenantId);
        stocktake.setLegalEntityCode(warehouse.getLegalEntityCode());
        stocktake.setWarehouseId(warehouse.getId());
        stocktake.setSkuCode(request.getSkuCode());
        stocktake.setBatchId(slice.batch() == null ? null : slice.batch().getId());
        stocktake.setBatchNo(slice.batch() == null ? null : slice.batch().getBatchNo());
        stocktake.setBookQty(book);
        stocktake.setActualQty(actual);
        stocktake.setDifferenceQty(difference);
        stocktake.setReason(reason);
        stocktake.setStatus("APPROVED");
        stocktake.setSourceDocumentId(documentId);
        stocktake.setConfirmationActionId(action);
        stocktake.setBusinessDate(businessDate);
        stocktake.setConfirmedAt(confirmedAt);
        stocktake.setConfirmedBy(actor.username());
        stocktake.setConfirmedByUserId(actor.userId() > 0 ? actor.userId() : null);
        stocktake.setBookValue(bookValue);
        stocktake.setUnitCost(unitCost);
        stocktake.setAdjustmentValue(valueDelta);
        try {
            stocktakeMapper.insert(stocktake);
        } catch (DuplicateKeyException exception) {
            InvStocktake concurrent = findStocktake(tenantId, action, true);
            if (concurrent == null) {
                throw exception;
            }
            return replayStocktake(concurrent, warehouse, request.getSkuCode(), batchNo, documentId,
                    actual, reason, dateSpecified ? businessDate : null);
        }
        if (difference.signum() != 0) {
            adjustCountedBatch(slice.batch(), actual);
            balance.setAvailableQty(available);
            balance.setValue(adjustedValue);
            updateAverageCost(balance);
            requireUpdated(balanceMapper.updateById(balance), "盘点余额更新失败");
            InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(), "ADJUST",
                    difference.abs(), unitCost, valueDelta, "STOCKTAKE",
                    action, documentId, stocktake.getId().toString(), businessDate.format(DATE_TIME));
            movement.setBatchNo(stocktake.getBatchNo());
            movementPublisher.prepareStocktakeIdentity(movement, warehouse.getWarehouseCode());
            movementMapper.insert(movement);
            stocktake.setMovementId(movement.getId());
            stocktake.setCurrencyCode(movement.getCurrencyCode());
            requireUpdated(stocktakeMapper.updateById(stocktake), "盘点流水关联失败");
            movementPublisher.publishStocktake(movement, stocktake);
        }
        return stocktakeView(stocktake, warehouse.getWarehouseCode());
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<InventoryOperationViews.StocktakeVO> stocktakes(
            Long tenantId, String warehouseCode, String skuCode, int page, int size) {
        InvWarehouse warehouse = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getWarehouseCode, warehouseCode)
                .last("LIMIT 1"));
        if (warehouse == null) {
            throw new BusinessException(404, "仓库不存在");
        }
        Page<InvStocktake> result = stocktakeMapper.selectPage(new Page<>(page, size), new LambdaQueryWrapper<InvStocktake>()
                .eq(InvStocktake::getTenantId, tenantId)
                .eq(InvStocktake::getWarehouseId, warehouse.getId())
                .eq(skuCode != null && !skuCode.isBlank(), InvStocktake::getSkuCode, skuCode)
                .orderByDesc(InvStocktake::getId));
        return new PageResult<>(result.getRecords().stream()
                .map(row -> stocktakeView(row, warehouse.getWarehouseCode())).toList(),
                result.getTotal(), result.getSize(), result.getCurrent());
    }

    private InvStocktake findStocktake(Long tenant, String action, boolean lock) {
        return stocktakeMapper.selectOne(new LambdaQueryWrapper<InvStocktake>()
                .eq(InvStocktake::getTenantId, tenant)
                .eq(InvStocktake::getConfirmationActionId, action)
                .last(lock ? "FOR UPDATE" : "LIMIT 1"));
    }

    private InvStocktake historicalStocktake(Long tenant, InvWarehouse warehouse, String skuCode, String document) {
        List<InvStocktake> rows = stocktakeMapper.selectList(new LambdaQueryWrapper<InvStocktake>()
                .eq(InvStocktake::getTenantId, tenant)
                .eq(InvStocktake::getWarehouseId, warehouse.getId())
                .eq(InvStocktake::getSkuCode, skuCode)
                .eq(InvStocktake::getSourceDocumentId, document)
                .eq(InvStocktake::getStatus, "APPROVED")
                .isNull(InvStocktake::getConfirmationActionId)
                .last("LIMIT 2"));
        if (rows.size() > 1) {
            throw new BusinessException(409, "历史盘点来源存在多条记录，须核对后使用独立确认动作");
        }
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private InventoryOperationViews.StocktakeVO replayStocktake(
            InvStocktake row, InvWarehouse warehouse, String skuCode, String batch,
            String document, BigDecimal actual, String reason, LocalDateTime requestedDate) {
        boolean sameBatch = batch == null ? row.getBatchNo() == null : batch.equalsIgnoreCase(row.getBatchNo());
        if (!warehouse.getId().equals(row.getWarehouseId()) || !skuCode.equals(row.getSkuCode())
                || !sameBatch || !document.equals(row.getSourceDocumentId())
                || actual.compareTo(row.getActualQty()) != 0 || !reason.equals(row.getReason())
                || requestedDate != null && !requestedDate.equals(row.getBusinessDate())) {
            throw new BusinessException(409, "相同盘点确认动作绑定了不同盘点事实");
        }
        return stocktakeView(row, warehouse.getWarehouseCode());
    }

    private StocktakeSlice stocktakeSlice(Long tenant, InvWarehouse warehouse, String skuCode,
                                         String batchNo, InvStockBalance balance) {
        List<InvBatch> availableBatches = batchMapper.lockProductionBatches(
                        tenant, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode, batchNo, null)
                .stream().filter(batch -> "ACTIVE".equals(batch.getStatus())
                        && "AVAILABLE".equals(batch.getQualityStatus())).toList();
        if (batchNo != null) {
            if (availableBatches.size() != 1) {
                throw new BusinessException(409, "盘点批次不存在或未在可用库存中");
            }
            InvBatch batch = availableBatches.getFirst();
            if (batch.getQuantity().compareTo(balance.getAvailableQty()) > 0) {
                throw new BusinessException(409, "批次数量超过仓库账面数量，须先对账");
            }
            return new StocktakeSlice(batch.getQuantity(), batch);
        }
        BigDecimal tracked = availableBatches.stream().map(InvBatch::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal unbatched = balance.getAvailableQty().subtract(tracked);
        if (unbatched.signum() < 0) {
            throw new BusinessException(409, "批次数量超过仓库账面数量，须先对账");
        }
        return new StocktakeSlice(unbatched, null);
    }

    private void adjustCountedBatch(InvBatch batch, BigDecimal actual) {
        if (batch == null) {
            return;
        }
        if (batch.getQuantity().signum() == 0) {
            throw new BusinessException(409, "指定批次缺少原数量及价值基础");
        }
        BigDecimal batchValue = prorate(batch.getValue(), actual, batch.getQuantity());
        if (batchValue.precision() > 19) {
            throw new BusinessException(409, "盘点后的批次价值超出范围");
        }
        batch.setValue(batchValue);
        batch.setQuantity(actual);
        if (actual.signum() == 0) {
            batch.setStatus("CONSUMED");
        }
        requireUpdated(batchMapper.updateById(batch), "盘点批次已变更");
    }

    private InventoryOperationViews.StocktakeVO stocktakeView(InvStocktake stocktake, String warehouseCode) {
        return InventoryOperationViews.StocktakeVO.builder()
                .id(stocktake.getId())
                .warehouseCode(warehouseCode)
                .legalEntityCode(stocktake.getLegalEntityCode())
                .skuCode(stocktake.getSkuCode())
                .batchNo(stocktake.getBatchNo())
                .bookQty(stocktake.getBookQty().toPlainString())
                .actualQty(stocktake.getActualQty().toPlainString())
                .differenceQty(stocktake.getDifferenceQty().toPlainString())
                .reason(stocktake.getReason())
                .sourceDocumentId(stocktake.getSourceDocumentId())
                .confirmationActionId(stocktake.getConfirmationActionId())
                .businessDate(stocktake.getBusinessDate() == null ? null : stocktake.getBusinessDate().format(DATE_TIME))
                .confirmedAt(stocktake.getConfirmedAt() == null ? null : stocktake.getConfirmedAt().format(DATE_TIME))
                .confirmedByUserId(stocktake.getConfirmedByUserId())
                .confirmedBy(stocktake.getConfirmedBy())
                .movementId(stocktake.getMovementId())
                .bookValue(decimalString(stocktake.getBookValue()))
                .unitCost(decimalString(stocktake.getUnitCost()))
                .adjustmentValue(decimalString(stocktake.getAdjustmentValue()))
                .currencyCode(stocktake.getCurrencyCode())
                .build();
    }

    private String decimalString(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private record StocktakeSlice(BigDecimal bookQty, InvBatch batch) {
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryOperationViews.TransferVO transfer(Long tenantId, InventoryRequests.TransferRequest request) {
        BigDecimal quantity = positive(request.getQuantity(), "调拨数量");
        InvWarehouse from = requireWarehouse(tenantId, request.getFromWarehouseCode());
        InvWarehouse to = requireWarehouse(tenantId, request.getToWarehouseCode());
        if (from.getId().equals(to.getId())) {
            throw new BusinessException(400, "调出与调入仓库不能相同");
        }
        InvStockBalance source = lockBalance(tenantId, from, request.getSkuCode());
        InvStockBalance target = ensureBalance(tenantId, to, request.getSkuCode());
        if (source.getAvailableQty().compareTo(quantity) < 0) {
            throw new BusinessException(409, "调出仓库可用库存不足");
        }
        BigDecimal unitCost = source.getAvgCost();
        BigDecimal value = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        source.setAvailableQty(source.getAvailableQty().subtract(quantity));
        source.setValue(source.getValue().subtract(value).setScale(2, RoundingMode.HALF_UP));
        target.setAvailableQty(target.getAvailableQty().add(quantity));
        target.setValue(target.getValue().add(value).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(source);
        updateAverageCost(target);
        requireUpdated(balanceMapper.updateById(source), "调出仓库余额更新失败");
        requireUpdated(balanceMapper.updateById(target), "调入仓库余额更新失败");
        InvTransfer transfer = new InvTransfer();
        transfer.setTenantId(tenantId);
        transfer.setLegalEntityCode(from.getLegalEntityCode());
        transfer.setFromWarehouseId(from.getId());
        transfer.setToWarehouseId(to.getId());
        transfer.setSkuCode(request.getSkuCode());
        transfer.setQuantity(quantity);
        transfer.setUnitCost(unitCost);
        transfer.setValue(value);
        transfer.setSourceActionId(request.getSourceActionId());
        transfer.setBusinessDate(parseDate(request.getBusinessDate()));
        transferMapper.insert(transfer);
        InvStockMovement transferOut = movement(tenantId, from, request.getSkuCode(), "TRANSFER_OUT",
                quantity, unitCost, value, "TRANSFER", request.getSourceActionId() + ":OUT",
                request.getSourceActionId(), request.getSourceActionId(), request.getBusinessDate());
        movementMapper.insert(transferOut);
        movementPublisher.publish(transferOut);
        InvStockMovement transferIn = movement(tenantId, to, request.getSkuCode(), "TRANSFER_IN",
                quantity, unitCost, value, "TRANSFER", request.getSourceActionId() + ":IN",
                request.getSourceActionId(), request.getSourceActionId(), request.getBusinessDate());
        movementMapper.insert(transferIn);
        movementPublisher.publish(transferIn);
        return InventoryOperationViews.TransferVO.builder()
                .id(transfer.getId())
                .skuCode(request.getSkuCode())
                .quantity(quantity.toPlainString())
                .unitCost(unitCost.toPlainString())
                .value(value.toPlainString())
                .sourceActionId(request.getSourceActionId())
                .build();
    }

    /** {@inheritDoc} */
    @Override
    public List<InventoryViews.MovementVO> movements(Long tenantId, String warehouseCode, String skuCode) {
        InvWarehouse warehouse = requireWarehouse(tenantId, warehouseCode);
        return movementMapper.selectList(new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, tenantId)
                        .eq(InvStockMovement::getWarehouseId, warehouse.getId())
                        .eq(InvStockMovement::getSkuCode, skuCode)
                        .orderByDesc(InvStockMovement::getId))
                .stream().map(this::toMovementVO).toList();
    }

    private InvWarehouse requireWarehouse(Long tenantId, String code) {
        InvWarehouse warehouse = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getWarehouseCode, code)
                .eq(InvWarehouse::getStatus, 1)
                .last("LIMIT 1"));
        if (warehouse == null) {
            throw new BusinessException(404, "仓库不存在或已停用");
        }
        return warehouse;
    }

    private InvStockBalance lockBalance(Long tenantId, InvWarehouse warehouse, String skuCode) {
        InvStockBalance balance = balanceMapper.selectForUpdate(
                tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode);
        if (balance == null) {
            throw new BusinessException(409, "库存余额不存在，先完成收货");
        }
        return balance;
    }

    private InvStockBalance ensureBalance(Long tenantId, InvWarehouse warehouse, String skuCode) {
        InvStockBalance balance = balanceMapper.selectForUpdate(
                tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode);
        if (balance != null) {
            return balance;
        }
        InvStockBalance created = new InvStockBalance();
        created.setTenantId(tenantId);
        created.setLegalEntityCode(warehouse.getLegalEntityCode());
        created.setWarehouseId(warehouse.getId());
        created.setSkuCode(skuCode);
        created.setPendingQty(BigDecimal.ZERO);
        created.setAvailableQty(BigDecimal.ZERO);
        created.setRejectedQty(BigDecimal.ZERO);
        created.setReservedQty(BigDecimal.ZERO);
        created.setValue(BigDecimal.ZERO);
        created.setAvgCost(BigDecimal.ZERO);
        created.setVersion(0);
        balanceMapper.insert(created);
        return balanceMapper.selectForUpdate(
                tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode);
    }

    private void updateAverageCost(InvStockBalance balance) {
        if (balance.getAvailableQty().signum() == 0) {
            balance.setAvgCost(BigDecimal.ZERO);
            return;
        }
        balance.setAvgCost(balance.getValue().divide(
                balance.getAvailableQty(), 6, RoundingMode.HALF_UP));
    }

    private InvStockMovement movement(Long tenantId, InvWarehouse warehouse, String skuCode,
                                      String type, BigDecimal quantity, BigDecimal unitCost,
                                      BigDecimal value, String domain, String actionId,
                                      String documentId, String lineId, String businessDate) {
        InvStockMovement movement = new InvStockMovement();
        movement.setTenantId(tenantId);
        movement.setLegalEntityCode(warehouse.getLegalEntityCode());
        movement.setWarehouseId(warehouse.getId());
        movement.setSkuCode(skuCode);
        movement.setMovementType(type);
        movement.setQuantity(quantity);
        movement.setUnitCost(unitCost);
        movement.setValue(value);
        movement.setMovementStatus("POSTED");
        movement.setSourceDomain(domain);
        movement.setSourceActionId(actionId);
        movement.setSourceDocumentId(documentId == null ? "" : documentId);
        movement.setSourceLineId(lineId == null ? "" : lineId);
        movement.setBusinessDate(parseDate(businessDate));
        return movement;
    }

    private InventoryViews.MovementVO toMovementVO(InvStockMovement movement) {
        return InventoryViews.MovementVO.builder()
                .id(movement.getId())
                .movementType(movement.getMovementType())
                .skuCode(movement.getSkuCode())
                .quantity(movement.getQuantity().toPlainString())
                .status(movement.getMovementStatus())
                .sourceActionId(movement.getSourceActionId())
                .sourceLineId(movement.getSourceLineId())
                .businessDate(movement.getBusinessDate() == null ? null
                        : movement.getBusinessDate().format(DATE_TIME))
                .build();
    }

    private InventoryOperationViews.ReservationVO toReservationVO(InvReservation reservation) {
        return InventoryOperationViews.ReservationVO.builder()
                .id(reservation.getId())
                .skuCode(reservation.getSkuCode())
                .quantity(reservation.getQuantity().toPlainString())
                .remainingQuantity(reservedRemaining(reservation).toPlainString())
                .status(reservation.getStatus())
                .sourceActionId(reservation.getSourceActionId())
                .build();
    }

    private BigDecimal positive(String value, String label) {
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, label + "格式无效");
        }
        if (parsed.signum() <= 0) {
            throw new BusinessException(400, label + "必须为正数");
        }
        return parsed;
    }

    private BigDecimal nonNegative(String value, String label) {
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, label + "格式无效");
        }
        if (parsed.signum() < 0) {
            throw new BusinessException(400, label + "不能为负数");
        }
        return parsed;
    }

    private LocalDateTime parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value, DATE_TIME);
        } catch (Exception exception) {
            try {
                return LocalDate.parse(value).atStartOfDay();
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    private void requireUpdated(int updated, String message) {
        if (updated == 0) {
            throw new BusinessException(409, message);
        }
    }
}
