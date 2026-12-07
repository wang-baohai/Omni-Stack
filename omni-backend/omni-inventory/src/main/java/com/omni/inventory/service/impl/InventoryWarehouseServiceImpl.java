package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.inventory.dto.InventoryWarehouseDtos;
import com.omni.inventory.entity.InvBatch;
import com.omni.inventory.entity.InvReplenishmentPolicy;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvTransfer;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvBatchMapper;
import com.omni.inventory.mapper.InvReplenishmentPolicyMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvTransferMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryStockMovementPublisher;
import com.omni.inventory.service.InventoryWarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 多仓调拨、批次追溯与补货实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class InventoryWarehouseServiceImpl implements InventoryWarehouseService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InvWarehouseMapper warehouseMapper;
    private final InvStockBalanceMapper balanceMapper;
    private final InvTransferMapper transferMapper;
    private final InvStockMovementMapper movementMapper;
    private final InvBatchMapper batchMapper;
    private final InvReplenishmentPolicyMapper policyMapper;
    private final InventoryStockMovementPublisher movementPublisher;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryWarehouseDtos.TransferView ship(
            Long tenantId, InventoryWarehouseDtos.TransferShipRequest request) {
        InvTransfer existing = transferMapper.selectOne(new LambdaQueryWrapper<InvTransfer>()
                .eq(InvTransfer::getTenantId, tenantId)
                .eq(InvTransfer::getSourceActionId, request.getSourceActionId())
                .last("LIMIT 1"));
        if (existing != null) {
            return transferView(tenantId, existing);
        }
        BigDecimal quantity = positive(request.getQuantity(), "调拨数量");
        InvWarehouse from = requireWarehouse(tenantId, request.getFromWarehouseCode());
        InvWarehouse to = requireWarehouse(tenantId, request.getToWarehouseCode());
        if (from.getId().equals(to.getId())) {
            throw new BusinessException(400, "调出与调入仓库不能相同");
        }
        if (!from.getLegalEntityCode().equals(to.getLegalEntityCode())) {
            throw new BusinessException(409, "跨法人调拨需通过内部交易处理");
        }
        InvStockBalance source = lockBalance(tenantId, from, request.getSkuCode());
        if (source.getAvailableQty().subtract(source.getReservedQty()).compareTo(quantity) < 0) {
            throw new BusinessException(409, "调出仓库可用库存不足");
        }
        ensureBalance(tenantId, to, request.getSkuCode());
        BigDecimal unitCost = source.getAvgCost();
        BigDecimal value = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        source.setAvailableQty(source.getAvailableQty().subtract(quantity));
        source.setValue(source.getValue().subtract(value).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(source);
        requireUpdated(balanceMapper.updateById(source), "调出仓库余额更新失败");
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
        transfer.setStatus("IN_TRANSIT");
        transfer.setReceivedQuantity(ZERO);
        transfer.setBusinessDate(parseDate(request.getBusinessDate()));
        transferMapper.insert(transfer);
        InvStockMovement movement = movement(tenantId, from, request.getSkuCode(),
                request.getBatchNo(), "TRANSFER_OUT", quantity, unitCost, value,
                "TRANSFER", request.getSourceActionId() + ":OUT",
                request.getSourceActionId(), request.getSourceActionId(),
                request.getBusinessDate());
        movementMapper.insert(movement);
        movementPublisher.publish(movement);
        return transferView(tenantId, transfer);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryWarehouseDtos.TransferView receive(Long tenantId, Long transferId) {
        InvTransfer transfer = requireTransfer(tenantId, transferId);
        if ("RECEIVED".equals(transfer.getStatus())) {
            return transferView(tenantId, transfer);
        }
        if (!"IN_TRANSIT".equals(transfer.getStatus())) {
            throw new BusinessException(409, "调拨状态不允许接收");
        }
        InvWarehouse target = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getId, transfer.getToWarehouseId())
                .last("LIMIT 1"));
        if (target == null) {
            throw new BusinessException(404, "调入仓库不存在");
        }
        InvStockBalance balance = lockBalance(tenantId, target, transfer.getSkuCode());
        balance.setAvailableQty(balance.getAvailableQty().add(transfer.getQuantity()));
        balance.setValue(balance.getValue().add(transfer.getValue())
                .setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "调入仓库余额更新失败");
        transfer.setStatus("RECEIVED");
        transfer.setReceivedQuantity(transfer.getQuantity());
        transferMapper.updateById(transfer);
        InvStockMovement movement = movement(tenantId, target, transfer.getSkuCode(), null,
                "TRANSFER_IN", transfer.getQuantity(), transfer.getUnitCost(),
                transfer.getValue(), "TRANSFER", transfer.getSourceActionId() + ":IN",
                transfer.getSourceActionId(), transfer.getSourceActionId(),
                transfer.getBusinessDate() == null ? null
                        : transfer.getBusinessDate().format(DATE_TIME));
        movementMapper.insert(movement);
        movementPublisher.publish(movement);
        return transferView(tenantId, transfer);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryWarehouseDtos.BatchView receiveBatch(
            Long tenantId, InventoryWarehouseDtos.BatchReceiveRequest request) {
        InvBatch existing = batchMapper.selectOne(new LambdaQueryWrapper<InvBatch>()
                .eq(InvBatch::getTenantId, tenantId)
                .eq(InvBatch::getSourceActionId, request.getSourceActionId())
                .last("LIMIT 1"));
        if (existing != null) {
            return batchView(tenantId, existing);
        }
        BigDecimal quantity = positive(request.getQuantity(), "批次数量");
        BigDecimal unitCost = new BigDecimal(request.getUnitCost());
        if (unitCost.signum() < 0) {
            throw new BusinessException(400, "批次单位成本不能为负");
        }
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        String quality = request.getQualityStatus() == null ? "AVAILABLE" : request.getQualityStatus();
        if (request.getExpiryDate() != null && request.getExpiryDate().isBefore(LocalDate.now())) {
            quality = "EXPIRED";
        }
        ensureBalance(tenantId, warehouse, request.getSkuCode());
        InvStockBalance balance = lockBalance(tenantId, warehouse, request.getSkuCode());
        BigDecimal value = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
        boolean available = "AVAILABLE".equals(quality);
        if (available) {
            balance.setAvailableQty(balance.getAvailableQty().add(quantity));
            balance.setValue(balance.getValue().add(value).setScale(2, RoundingMode.HALF_UP));
            updateAverageCost(balance);
        } else {
            balance.setPendingQty(balance.getPendingQty().add(quantity));
        }
        requireUpdated(balanceMapper.updateById(balance), "批次入库余额更新失败");
        InvBatch batch = new InvBatch();
        batch.setTenantId(tenantId);
        batch.setLegalEntityCode(warehouse.getLegalEntityCode());
        batch.setWarehouseId(warehouse.getId());
        batch.setSkuCode(request.getSkuCode());
        batch.setBatchNo(request.getBatchNo());
        batch.setQuantity(quantity);
        batch.setValue(value);
        batch.setExpiryDate(request.getExpiryDate());
        batch.setQualityStatus(quality);
        batch.setSourceActionId(request.getSourceActionId());
        batch.setSourceDocumentId(request.getSourceDocumentId());
        batch.setStatus("ACTIVE");
        batch.setVersion(0);
        batch.setDeleted(0);
        batch.setCreateBy("inventory");
        batch.setUpdateBy("inventory");
        batchMapper.insert(batch);
        InvStockMovement movement = movement(tenantId, warehouse, request.getSkuCode(),
                request.getBatchNo(), available ? "RECEIPT_AVAILABLE" : "RECEIPT_PENDING",
                quantity, unitCost, value, "BATCH", request.getSourceActionId(),
                request.getSourceDocumentId(), request.getSourceActionId(),
                request.getBusinessDate());
        movementMapper.insert(movement);
        movementPublisher.publish(movement);
        return batchView(tenantId, batch);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryWarehouseDtos.BatchView releaseBatch(Long tenantId, Long batchId) {
        InvBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<InvBatch>()
                .eq(InvBatch::getTenantId, tenantId)
                .eq(InvBatch::getId, batchId)
                .last("LIMIT 1"));
        if (batch == null) {
            throw new BusinessException(404, "批次不存在");
        }
        if ("AVAILABLE".equals(batch.getQualityStatus())) {
            return batchView(tenantId, batch);
        }
        if (!"QUARANTINED".equals(batch.getQualityStatus())) {
            throw new BusinessException(409, "过期批次不能释放到可用量");
        }
        if (batch.getQuantity().signum() <= 0) {
            throw new BusinessException(409, "批次没有可释放的数量");
        }
        InvWarehouse warehouse = warehouseMapper.selectById(batch.getWarehouseId());
        InvStockBalance balance = lockBalance(tenantId, warehouse, batch.getSkuCode());
        if (balance.getPendingQty().compareTo(batch.getQuantity()) < 0) {
            throw new BusinessException(409, "待检数量不足以释放批次");
        }
        balance.setPendingQty(balance.getPendingQty().subtract(batch.getQuantity()));
        balance.setAvailableQty(balance.getAvailableQty().add(batch.getQuantity()));
        balance.setValue(balance.getValue().add(batch.getValue()).setScale(2, RoundingMode.HALF_UP));
        updateAverageCost(balance);
        requireUpdated(balanceMapper.updateById(balance), "批次释放余额更新失败");
        batch.setQualityStatus("AVAILABLE");
        requireUpdated(batchMapper.updateById(batch), "批次已变更，释放失败");
        InvStockMovement release = movement(tenantId, warehouse, batch.getSkuCode(), batch.getBatchNo(),
                "RELEASE", batch.getQuantity(), batch.getValue().divide(batch.getQuantity(), 6, RoundingMode.HALF_UP),
                batch.getValue(), "BATCH", "BATCH-RELEASE:" + batch.getId(),
                batch.getSourceDocumentId(), batch.getSourceActionId(), LocalDateTime.now().format(DATE_TIME));
        movementMapper.insert(release);
        movementPublisher.publish(release);
        return batchView(tenantId, batch);
    }

    /** {@inheritDoc} */
    @Override
    public List<InventoryWarehouseDtos.BatchView> batches(
            Long tenantId, String warehouseCode, String skuCode) {
        InvWarehouse warehouse = requireWarehouse(tenantId, warehouseCode);
        return batchMapper.selectList(new LambdaQueryWrapper<InvBatch>()
                        .eq(InvBatch::getTenantId, tenantId)
                        .eq(InvBatch::getWarehouseId, warehouse.getId())
                        .eq(InvBatch::getSkuCode, skuCode)
                        .orderByAsc(InvBatch::getExpiryDate)
                        .orderByAsc(InvBatch::getId))
                .stream().map(batch -> batchView(tenantId, batch)).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InventoryWarehouseDtos.ReplenishmentLine savePolicy(
            Long tenantId, InventoryWarehouseDtos.PolicyRequest request) {
        InvWarehouse warehouse = requireWarehouse(tenantId, request.getWarehouseCode());
        if (request.getTargetQty().compareTo(request.getReorderPoint()) < 0) {
            throw new BusinessException(409, "目标数量不能小于补货点");
        }
        InvReplenishmentPolicy policy = policyMapper.selectOne(
                new LambdaQueryWrapper<InvReplenishmentPolicy>()
                        .eq(InvReplenishmentPolicy::getTenantId, tenantId)
                        .eq(InvReplenishmentPolicy::getWarehouseId, warehouse.getId())
                        .eq(InvReplenishmentPolicy::getSkuCode, request.getSkuCode())
                        .last("LIMIT 1"));
        if (policy == null) {
            policy = new InvReplenishmentPolicy();
            policy.setTenantId(tenantId);
            policy.setLegalEntityCode(warehouse.getLegalEntityCode());
            policy.setWarehouseId(warehouse.getId());
            policy.setSkuCode(request.getSkuCode());
            policy.setStatus("ACTIVE");
            policy.setVersion(0);
            policy.setDeleted(0);
            policy.setCreateBy("inventory");
            policy.setUpdateBy("inventory");
        }
        policy.setReorderPoint(request.getReorderPoint());
        policy.setTargetQty(request.getTargetQty());
        policy.setLeadDays(request.getLeadDays());
        policy.setUpdateBy("inventory");
        if (policy.getId() == null) {
            policyMapper.insert(policy);
        } else {
            policyMapper.updateById(policy);
        }
        return replenishmentLine(tenantId, warehouse, policy);
    }

    /** {@inheritDoc} */
    @Override
    public InventoryWarehouseDtos.ReplenishmentView replenishment(
            Long tenantId, String warehouseCode) {
        InvWarehouse warehouse = requireWarehouse(tenantId, warehouseCode);
        List<InventoryWarehouseDtos.ReplenishmentLine> lines = new ArrayList<>();
        for (InvReplenishmentPolicy policy : policyMapper.selectList(
                new LambdaQueryWrapper<InvReplenishmentPolicy>()
                        .eq(InvReplenishmentPolicy::getTenantId, tenantId)
                        .eq(InvReplenishmentPolicy::getWarehouseId, warehouse.getId())
                        .eq(InvReplenishmentPolicy::getStatus, "ACTIVE")
                        .orderByAsc(InvReplenishmentPolicy::getSkuCode))) {
            lines.add(replenishmentLine(tenantId, warehouse, policy));
        }
        InventoryWarehouseDtos.ReplenishmentView view =
                new InventoryWarehouseDtos.ReplenishmentView();
        view.setWarehouseCode(warehouseCode);
        view.setLines(lines);
        view.setGeneratedAt(LocalDateTime.now().format(DATE_TIME));
        return view;
    }

    private InventoryWarehouseDtos.ReplenishmentLine replenishmentLine(
            Long tenantId, InvWarehouse warehouse, InvReplenishmentPolicy policy) {
        InvStockBalance balance = balanceMapper.selectOne(new LambdaQueryWrapper<InvStockBalance>()
                .eq(InvStockBalance::getTenantId, tenantId)
                .eq(InvStockBalance::getWarehouseId, warehouse.getId())
                .eq(InvStockBalance::getSkuCode, policy.getSkuCode())
                .last("LIMIT 1"));
        BigDecimal available = balance == null ? ZERO
                : balance.getAvailableQty().subtract(balance.getReservedQty());
        BigDecimal inTransit = ZERO;
        for (InvTransfer transfer : transferMapper.selectList(new LambdaQueryWrapper<InvTransfer>()
                .eq(InvTransfer::getTenantId, tenantId)
                .eq(InvTransfer::getToWarehouseId, warehouse.getId())
                .eq(InvTransfer::getSkuCode, policy.getSkuCode())
                .eq(InvTransfer::getStatus, "IN_TRANSIT"))) {
            inTransit = inTransit.add(transfer.getQuantity().subtract(transfer.getReceivedQuantity()));
        }
        BigDecimal projected = available.add(inTransit);
        BigDecimal suggested = projected.compareTo(policy.getReorderPoint()) < 0
                ? policy.getTargetQty().subtract(projected).max(ZERO) : ZERO;
        InventoryWarehouseDtos.ReplenishmentLine line =
                new InventoryWarehouseDtos.ReplenishmentLine();
        line.setWarehouseCode(warehouse.getWarehouseCode());
        line.setSkuCode(policy.getSkuCode());
        line.setAvailableQty(available.setScale(6, RoundingMode.HALF_UP).toPlainString());
        line.setInTransitQty(inTransit.setScale(6, RoundingMode.HALF_UP).toPlainString());
        line.setReorderPoint(policy.getReorderPoint().toPlainString());
        line.setTargetQty(policy.getTargetQty().toPlainString());
        line.setSuggestedQty(suggested.setScale(6, RoundingMode.HALF_UP).toPlainString());
        line.setLeadDays(policy.getLeadDays());
        line.setStatus(suggested.signum() > 0 ? "REPLENISH" : "OK");
        return line;
    }

    private InvStockBalance lockBalance(
            Long tenantId, InvWarehouse warehouse, String skuCode) {
        ensureBalance(tenantId, warehouse, skuCode);
        InvStockBalance balance = balanceMapper.selectForUpdate(
                tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode);
        if (balance == null) {
            throw new BusinessException(409, "库存余额不存在");
        }
        return balance;
    }

    private void ensureBalance(Long tenantId, InvWarehouse warehouse, String skuCode) {
        InvStockBalance existing = balanceMapper.selectOne(new LambdaQueryWrapper<InvStockBalance>()
                .eq(InvStockBalance::getTenantId, tenantId)
                .eq(InvStockBalance::getLegalEntityCode, warehouse.getLegalEntityCode())
                .eq(InvStockBalance::getWarehouseId, warehouse.getId())
                .eq(InvStockBalance::getSkuCode, skuCode)
                .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        InvStockBalance balance = new InvStockBalance();
        balance.setTenantId(tenantId);
        balance.setLegalEntityCode(warehouse.getLegalEntityCode());
        balance.setWarehouseId(warehouse.getId());
        balance.setSkuCode(skuCode);
        balance.setPendingQty(ZERO);
        balance.setAvailableQty(ZERO);
        balance.setRejectedQty(ZERO);
        balance.setReservedQty(ZERO);
        balance.setValue(ZERO);
        balance.setAvgCost(ZERO);
        balance.setVersion(0);
        try {
            balanceMapper.insert(balance);
        } catch (DuplicateKeyException ignored) {
            // 并发创建时由唯一键兜底，随后锁定既有行
        }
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

    private InvTransfer requireTransfer(Long tenantId, Long id) {
        InvTransfer transfer = transferMapper.selectOne(new LambdaQueryWrapper<InvTransfer>()
                .eq(InvTransfer::getTenantId, tenantId)
                .eq(InvTransfer::getId, id)
                .last("LIMIT 1"));
        if (transfer == null) {
            throw new BusinessException(404, "调拨不存在");
        }
        return transfer;
    }

    private InvStockMovement movement(
            Long tenantId, InvWarehouse warehouse, String skuCode, String batchNo,
            String type, BigDecimal quantity, BigDecimal unitCost, BigDecimal value,
            String domain, String actionId, String documentId, String lineId,
            String businessDate) {
        InvStockMovement movement = new InvStockMovement();
        movement.setTenantId(tenantId);
        movement.setLegalEntityCode(warehouse.getLegalEntityCode());
        movement.setWarehouseId(warehouse.getId());
        movement.setSkuCode(skuCode);
        movement.setBatchNo(batchNo);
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

    private InventoryWarehouseDtos.TransferView transferView(Long tenantId, InvTransfer transfer) {
        InvWarehouse from = warehouseMapper.selectById(transfer.getFromWarehouseId());
        InvWarehouse to = warehouseMapper.selectById(transfer.getToWarehouseId());
        InventoryWarehouseDtos.TransferView view = new InventoryWarehouseDtos.TransferView();
        view.setId(transfer.getId());
        view.setFromWarehouseCode(from == null ? null : from.getWarehouseCode());
        view.setToWarehouseCode(to == null ? null : to.getWarehouseCode());
        view.setSkuCode(transfer.getSkuCode());
        view.setQuantity(transfer.getQuantity().toPlainString());
        view.setReceivedQuantity(transfer.getReceivedQuantity() == null
                ? "0" : transfer.getReceivedQuantity().toPlainString());
        view.setUnitCost(transfer.getUnitCost() == null
                ? null : transfer.getUnitCost().toPlainString());
        view.setValue(transfer.getValue() == null ? null : transfer.getValue().toPlainString());
        view.setSourceActionId(transfer.getSourceActionId());
        view.setStatus(transfer.getStatus());
        return view;
    }

    private InventoryWarehouseDtos.BatchView batchView(Long tenantId, InvBatch batch) {
        InvWarehouse warehouse = warehouseMapper.selectById(batch.getWarehouseId());
        InventoryWarehouseDtos.BatchView view = new InventoryWarehouseDtos.BatchView();
        view.setId(batch.getId());
        view.setWarehouseCode(warehouse == null ? null : warehouse.getWarehouseCode());
        view.setSkuCode(batch.getSkuCode());
        view.setBatchNo(batch.getBatchNo());
        view.setQuantity(batch.getQuantity().toPlainString());
        view.setValue(batch.getValue().toPlainString());
        view.setExpiryDate(batch.getExpiryDate() == null ? null : batch.getExpiryDate().toString());
        view.setQualityStatus(batch.getQualityStatus());
        view.setSourceActionId(batch.getSourceActionId());
        view.setSourceDocumentId(batch.getSourceDocumentId());
        view.setStatus(batch.getStatus());
        view.setAvailable("AVAILABLE".equals(batch.getQualityStatus()) ? "true" : "false");
        return view;
    }

    private void updateAverageCost(InvStockBalance balance) {
        if (balance.getAvailableQty().signum() == 0) {
            balance.setAvgCost(ZERO);
            return;
        }
        balance.setAvgCost(balance.getValue()
                .divide(balance.getAvailableQty(), 6, RoundingMode.HALF_UP));
    }

    private BigDecimal positive(String value, String field) {
        try {
            BigDecimal decimal = new BigDecimal(value);
            if (decimal.signum() <= 0) {
                throw new BusinessException(400, field + "必须大于零");
            }
            return decimal;
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, field + "格式错误");
        }
    }

    private void requireUpdated(int updated, String message) {
        if (updated == 0) {
            throw new BusinessException(409, message);
        }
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
}
