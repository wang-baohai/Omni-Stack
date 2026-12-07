package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.inventory.client.MasterInventoryIdentityClient;
import com.omni.inventory.entity.InvBatch;
import com.omni.inventory.entity.InvOpeningBatch;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvBatchMapper;
import com.omni.inventory.mapper.InvOpeningBatchMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryOpeningService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 库存期初在本地事务初始化余额和批次，Finance 期初凭证承担总账入账。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryOpeningServiceImpl implements InventoryOpeningService {

    private static final String OPENING = "OPENING";
    private static final Pattern QUANTITY = Pattern.compile("[0-9]{1,13}(\\.[0-9]{1,6})?");
    private static final Pattern VALUE = Pattern.compile("[0-9]{1,17}(\\.[0-9]{1,2})?");

    private final InvOpeningBatchMapper openings;
    private final InvWarehouseMapper warehouses;
    private final InvStockBalanceMapper balances;
    private final InvStockMovementMapper movements;
    private final InvBatchMapper batches;
    private final MasterInventoryIdentityClient master;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public InventoryOpeningContracts.Receipt importOpening(Long tenantId, InventoryOpeningContracts.Command command) {
        validate(command);
        List<PreparedLine> lines = prepareLines(command);
        String digest = sha256(List.of(command.batchKey(), command.financeVoucherId(), command.legalEntityCode(),
                command.currencyCode(), command.warehouseCode(), command.openingDate().toString(),
                lines.stream().map(PreparedLine::source).toList()));

        InvOpeningBatch existing = find(tenantId, command.batchKey());
        if (existing != null) {
            return replay(existing, digest);
        }
        if (command.replayOnly()) {
            throw new BusinessException(423, "会计期间未开放，不能首次写入库存期初");
        }

        Map<String, List<PreparedLine>> bySku = lines.stream().collect(Collectors.groupingBy(
                line -> line.source().skuCode(), LinkedHashMap::new, Collectors.toList()));
        var scope = resolveScope(tenantId, command, bySku);
        Map<String, InventoryOpeningContracts.Sku> catalog = scope.skus().stream().collect(
                Collectors.toMap(InventoryOpeningContracts.Sku::code, Function.identity()));
        requireBaseUnits(lines, catalog);

        InvWarehouse warehouse = warehouses.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getWarehouseCode, command.warehouseCode())
                .eq(InvWarehouse::getLegalEntityCode, command.legalEntityCode())
                .eq(InvWarehouse::getStatus, 1)
                .last("FOR UPDATE"));
        if (warehouse == null) {
            throw new BusinessException(404, "期初仓库不存在、已停用或不属于指定法人");
        }
        // 同仓期初串行。等锁时可能已有相同批次提交，此时复用刚保存的回执。
        existing = find(tenantId, command.batchKey());
        if (existing != null) {
            return replay(existing, digest);
        }

        InvOpeningBatch batch = new InvOpeningBatch();
        batch.setTenantId(tenantId);
        batch.setBatchKey(command.batchKey());
        batch.setFinanceVoucherId(command.financeVoucherId());
        batch.setLegalEntityCode(command.legalEntityCode());
        batch.setCurrencyCode(command.currencyCode());
        batch.setWarehouseCode(warehouse.getWarehouseCode());
        batch.setOpeningDate(command.openingDate());
        batch.setPayloadSha256(digest);
        batch.setTotalQuantity(sum(lines, PreparedLine::quantity));
        batch.setTotalValue(sum(lines, PreparedLine::value));
        try {
            openings.insert(batch);
            for (var entry : bySku.entrySet()) {
                String skuCode = entry.getKey();
                List<PreparedLine> skuLines = entry.getValue();
                insertBalance(tenantId, warehouse, skuCode, skuLines);
                insertBatches(tenantId, warehouse, skuCode, skuLines);
                for (PreparedLine line : skuLines) {
                    insertMovement(batch, warehouse, scope.legalEntityId(), catalog.get(skuCode).id(), line);
                }
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "期初凭证、库存位置或源行已被使用，请核对原回执");
        }
        log.info("库存期初已导入: inventoryOpeningId={}, financeVoucherId={}, lines={}",
                batch.getId(), batch.getFinanceVoucherId(), lines.size());
        return view(batch);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public InventoryOpeningContracts.Receipt receipt(Long tenantId, String batchKey) {
        InvOpeningBatch batch = find(tenantId, batchKey);
        return batch == null ? null : view(batch);
    }

    private void validate(InventoryOpeningContracts.Command command) {
        if (command == null || command.financeVoucherId() == null || command.financeVoucherId() <= 0
                || command.openingDate() == null || command.openingDate().isAfter(LocalDate.now())
                || command.lines() == null || command.lines().isEmpty()
                || command.lines().size() > InventoryOpeningContracts.MAX_LINES) {
            throw new BusinessException(400, "库存期初凭证、开账日期或行数不合法");
        }
        requireText(command.batchKey(), 128);
        requireText(command.legalEntityCode(), 64);
        requireText(command.warehouseCode(), 64);
        if (command.currencyCode() == null || !command.currencyCode().matches("[A-Z]{3}")) {
            throw new BusinessException(400, "库存期初币种无效");
        }
    }

    private List<PreparedLine> prepareLines(InventoryOpeningContracts.Command command) {
        var uniqueActions = new HashSet<String>();
        var lines = new ArrayList<PreparedLine>();
        for (var line : command.lines()) {
            if (line == null) {
                throw new BusinessException(400, "库存期初行不能为空");
            }
            requireText(line.sourceDocumentId(), 64);
            requireText(line.sourceLineId(), 64);
            requireText(line.skuCode(), 64);
            requireText(line.baseUnit(), 32);
            if (line.batchNo() != null) {
                requireText(line.batchNo(), 64);
            }
            if (line.expiryDate() != null && (line.batchNo() == null || line.expiryDate().isBefore(command.openingDate()))) {
                throw new BusinessException(400, "可用期初批次的有效期与开账日期不符");
            }
            BigDecimal quantity = decimal(line.quantity(), QUANTITY, 6);
            BigDecimal value = decimal(line.value(), VALUE, 2);
            if (quantity.signum() <= 0) {
                throw new BusinessException(400, "库存期初数量必须大于零");
            }
            var canonical = new InventoryOpeningContracts.Line(line.sourceDocumentId(), line.sourceLineId(),
                    line.skuCode(), line.baseUnit(), quantity.toPlainString(), value.toPlainString(),
                    line.batchNo(), line.expiryDate());
            String action = OPENING + ":" + sha256(List.of(command.legalEntityCode(), line.sourceDocumentId(), line.sourceLineId()));
            if (!uniqueActions.add(action)) {
                throw new BusinessException(400, "库存期初包含重复的旧账源行");
            }
            lines.add(new PreparedLine(canonical, action, quantity, value, unitCost(value, quantity)));
        }
        lines.sort(Comparator.comparing((PreparedLine line) -> line.source().skuCode())
                .thenComparing(PreparedLine::action));
        return lines;
    }

    private InventoryOpeningContracts.MasterScope resolveScope(Long tenantId, InventoryOpeningContracts.Command command,
            Map<String, List<PreparedLine>> bySku) {
        var response = master.openingScope(tenantId, tenantId, command.legalEntityCode(), List.copyOf(bySku.keySet()));
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "期初法人或 SKU 无法通过主数据核对");
        }
        var scope = response.getData();
        if (!tenantId.equals(scope.tenantId()) || scope.legalEntityId() == null
                || !command.legalEntityCode().equals(scope.legalEntityCode())
                || !command.currencyCode().equals(scope.baseCurrency()) || scope.skus() == null) {
            throw new BusinessException(409, "库存期初租户、法人或本位币与主数据不一致");
        }
        return scope;
    }

    private void requireBaseUnits(List<PreparedLine> lines, Map<String, InventoryOpeningContracts.Sku> catalog) {
        for (PreparedLine line : lines) {
            var sku = catalog.get(line.source().skuCode());
            if (sku == null || sku.id() == null || !line.source().baseUnit().equals(sku.baseUnit())) {
                throw new BusinessException(409, "期初 SKU 不存在、已停用或基本单位不一致: " + line.source().skuCode());
            }
        }
    }

    private void insertBalance(Long tenantId, InvWarehouse warehouse, String skuCode, List<PreparedLine> lines) {
        if (balances.selectForUpdate(tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), skuCode) != null
                || movements.exists(new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, tenantId).eq(InvStockMovement::getWarehouseId, warehouse.getId())
                        .eq(InvStockMovement::getSkuCode, skuCode))
                || batches.exists(new LambdaQueryWrapper<InvBatch>()
                        .eq(InvBatch::getTenantId, tenantId).eq(InvBatch::getWarehouseId, warehouse.getId())
                        .eq(InvBatch::getSkuCode, skuCode))) {
            throw new BusinessException(409, "库存位置已有余额、流水或批次: " + skuCode);
        }
        BigDecimal quantity = sum(lines, PreparedLine::quantity);
        BigDecimal value = sum(lines, PreparedLine::value);
        if (quantity.precision() > 19 || value.precision() > 19) {
            throw new BusinessException(400, "同一 SKU 的期初数量或价值超出库存精度: " + skuCode);
        }
        InvStockBalance balance = new InvStockBalance();
        balance.setTenantId(tenantId);
        balance.setLegalEntityCode(warehouse.getLegalEntityCode());
        balance.setWarehouseId(warehouse.getId());
        balance.setSkuCode(skuCode);
        balance.setAvailableQty(quantity);
        balance.setPendingQty(BigDecimal.ZERO);
        balance.setRejectedQty(BigDecimal.ZERO);
        balance.setReservedQty(BigDecimal.ZERO);
        balance.setValue(value);
        balance.setAvgCost(unitCost(value, quantity));
        balance.setVersion(0);
        balances.insert(balance);
    }

    private void insertBatches(Long tenantId, InvWarehouse warehouse, String skuCode, List<PreparedLine> lines) {
        var byBatch = lines.stream().filter(line -> line.source().batchNo() != null)
                .collect(Collectors.groupingBy(line -> line.source().batchNo(), LinkedHashMap::new, Collectors.toList()));
        for (var entry : byBatch.entrySet()) {
            var rows = entry.getValue();
            PreparedLine first = rows.getFirst();
            LocalDate expiry = first.source().expiryDate();
            if (rows.stream().anyMatch(row -> !Objects.equals(expiry, row.source().expiryDate()))) {
                throw new BusinessException(409, "同一库存批次的期初有效期不一致");
            }
            InvBatch lot = new InvBatch();
            lot.setTenantId(tenantId);
            lot.setLegalEntityCode(warehouse.getLegalEntityCode());
            lot.setWarehouseId(warehouse.getId());
            lot.setSkuCode(skuCode);
            lot.setBatchNo(entry.getKey());
            lot.setQuantity(sum(rows, PreparedLine::quantity));
            lot.setValue(sum(rows, PreparedLine::value));
            lot.setExpiryDate(expiry);
            lot.setSourceActionId(first.action());
            lot.setSourceDocumentId(first.source().sourceDocumentId());
            lot.setQualityStatus("AVAILABLE");
            lot.setStatus("ACTIVE");
            lot.setVersion(0);
            lot.setDeleted(0);
            lot.setCreateBy("opening");
            lot.setUpdateBy("opening");
            batches.insert(lot);
        }
    }

    private void insertMovement(InvOpeningBatch batch, InvWarehouse warehouse, Long legalEntityId, Long skuId,
                                PreparedLine line) {
        var source = line.source();
        InvStockMovement movement = new InvStockMovement();
        movement.setTenantId(batch.getTenantId());
        movement.setLegalEntityCode(batch.getLegalEntityCode());
        movement.setLegalEntityId(legalEntityId);
        movement.setWarehouseCode(warehouse.getWarehouseCode());
        movement.setWarehouseId(warehouse.getId());
        movement.setSkuCode(source.skuCode());
        movement.setSkuId(skuId);
        movement.setCurrencyCode(batch.getCurrencyCode());
        movement.setMovementType(OPENING);
        movement.setMovementStatus("POSTED");
        movement.setQuantity(line.quantity());
        movement.setUnitCost(line.unitCost());
        movement.setValue(line.value());
        movement.setBatchNo(source.batchNo());
        movement.setSourceDomain(OPENING);
        movement.setSourceActionId(line.action());
        movement.setSourceDocumentId(source.sourceDocumentId());
        movement.setSourceLineId(source.sourceLineId());
        movement.setOpeningBatchId(batch.getId());
        movement.setOpeningBaseUnit(source.baseUnit());
        movement.setOpeningExpiryDate(source.expiryDate());
        movement.setBusinessDate(batch.getOpeningDate().atStartOfDay());
        movements.insert(movement);
    }

    private InvOpeningBatch find(Long tenantId, String batchKey) {
        return openings.selectOne(new LambdaQueryWrapper<InvOpeningBatch>()
                .eq(InvOpeningBatch::getTenantId, tenantId).eq(InvOpeningBatch::getBatchKey, batchKey));
    }

    private InventoryOpeningContracts.Receipt replay(InvOpeningBatch batch, String digest) {
        if (!digest.equals(batch.getPayloadSha256())) {
            throw new BusinessException(409, "相同库存期初批次提交了不同内容");
        }
        return view(batch);
    }

    private InventoryOpeningContracts.Receipt view(InvOpeningBatch batch) {
        var rows = movements.selectList(new LambdaQueryWrapper<InvStockMovement>()
                        .eq(InvStockMovement::getTenantId, batch.getTenantId())
                        .eq(InvStockMovement::getOpeningBatchId, batch.getId()).orderByAsc(InvStockMovement::getId))
                .stream().map(row -> new InventoryOpeningContracts.ImportedLine(row.getId(), row.getSourceActionId(),
                        row.getSourceDocumentId(), row.getSourceLineId(), row.getSkuCode(), row.getSkuId(),
                        row.getOpeningBaseUnit(), row.getQuantity().toPlainString(), row.getValue().toPlainString(),
                        row.getBatchNo(), row.getOpeningExpiryDate())).toList();
        return new InventoryOpeningContracts.Receipt(batch.getId(), batch.getBatchKey(), batch.getFinanceVoucherId(),
                batch.getLegalEntityCode(), batch.getCurrencyCode(), batch.getWarehouseCode(), batch.getOpeningDate(),
                batch.getTotalQuantity().toPlainString(), batch.getTotalValue().toPlainString(), rows);
    }

    private void requireText(String text, int max) {
        if (text == null || text.isBlank() || text.length() > max || !text.equals(text.strip())) {
            throw new BusinessException(400, "库存期初来源、编码或单位格式无效");
        }
    }

    private BigDecimal decimal(String input, Pattern pattern, int scale) {
        if (input == null || !pattern.matcher(input).matches()) {
            throw new BusinessException(400, "库存期初数量或金额精度无效");
        }
        return new BigDecimal(input).setScale(scale);
    }

    private BigDecimal sum(List<PreparedLine> lines, Function<PreparedLine, BigDecimal> field) {
        return lines.stream().map(field).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal unitCost(BigDecimal value, BigDecimal quantity) {
        BigDecimal cost = value.divide(quantity, 6, RoundingMode.HALF_UP);
        if (cost.precision() > 19) {
            throw new BusinessException(400, "库存期初单位成本超出库存精度");
        }
        return cost;
    }

    private String sha256(Object value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(value)));
        } catch (NoSuchAlgorithmException | JsonProcessingException exception) {
            throw new IllegalStateException("无法计算库存期初来源摘要", exception);
        }
    }

    private record PreparedLine(InventoryOpeningContracts.Line source, String action, BigDecimal quantity,
                                BigDecimal value, BigDecimal unitCost) {
    }
}
