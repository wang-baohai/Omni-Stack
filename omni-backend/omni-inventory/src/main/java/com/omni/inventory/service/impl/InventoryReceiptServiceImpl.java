package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.inventory.dto.InventoryViews;
import com.omni.inventory.entity.InvInboxEvent;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvInboxEventMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryReceiptService;
import com.omni.inventory.service.InventoryStockMovementPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 仓储收货与库存余额服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryReceiptServiceImpl implements InventoryReceiptService {

    private static final String CONSUMER = "inventory-warehouse-receipt";
    private static final String EVENT_PREFIX = "procurement.warehouse-receipt.";
    private static final String CONFIRMED = "procurement.warehouse-receipt.confirmed.v1";
    private static final String RELEASED = "procurement.warehouse-receipt.quality-released.v1";
    private static final String REJECTED = "procurement.warehouse-receipt.quality-rejected.v1";
    private static final String SOURCE_DOMAIN = "PROCUREMENT";
    private static final String WAITING_MESSAGE = "缺少待检收货动作，等待前置事件";
    private static final TypeReference<Map<String, Object>> RECEIPT_PAYLOAD = new TypeReference<>() {};
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InvWarehouseMapper warehouseMapper;
    private final InvStockMovementMapper movementMapper;
    private final InvStockBalanceMapper balanceMapper;
    private final InvInboxEventMapper inboxMapper;
    private final ObjectMapper objectMapper;
    private final InventoryStockMovementPublisher movementPublisher;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ReceiptResult applyEvent(Map<String, Object> event) {
        if (event == null) {
            return ReceiptResult.IGNORED;
        }
        String eventId = text(event.get("eventId"));
        String eventType = text(event.get("eventType"));
        Long tenantId = number(event.get("tenantId"));
        if (eventId == null || eventType == null || tenantId == null || tenantId <= 0) {
            throw new BusinessException(400, "仓储事件缺少事件 ID、类型或租户");
        }
        if (!eventType.startsWith(EVENT_PREFIX)) {
            return ReceiptResult.IGNORED;
        }
        if (!CONFIRMED.equals(eventType) && !RELEASED.equals(eventType) && !REJECTED.equals(eventType)) {
            throw new BusinessException(400, "不支持的仓储事件版本: " + eventType);
        }
        Map<String, Object> payload = asMap(event.get("payload"));
        if (payload == null) {
            throw new BusinessException(400, "仓储事件缺少 payload");
        }
        String serialized = serialize(payload);
        String payloadHash = sha256(serialized);
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "procurement-event"));
        try {
            InvInboxEvent existing = inboxMapper.selectOne(new LambdaQueryWrapper<InvInboxEvent>()
                    .eq(InvInboxEvent::getTenantId, tenantId)
                    .eq(InvInboxEvent::getConsumerName, CONSUMER)
                    .eq(InvInboxEvent::getEventId, eventId)
                    .last("LIMIT 1"));
            if (existing != null) {
                if (eventType.equals(existing.getEventType()) && payloadHash.equals(existing.getPayloadSha256())) {
                    return ReceiptResult.valueOf(existing.getStatus());
                }
                throw new BusinessException(409, "相同事件 ID 绑定了不同业务内容");
            }
            ReceiptResult result = applyPayload(tenantId, eventType, payload);
            InvInboxEvent inbox = new InvInboxEvent();
            inbox.setTenantId(tenantId);
            inbox.setConsumerName(CONSUMER);
            inbox.setEventId(eventId);
            inbox.setEventType(eventType);
            inbox.setPayloadSha256(payloadHash);
            inbox.setStatus(result.name());
            if (result == ReceiptResult.WAITING_RECEIPT) {
                inbox.setReceiptPayload(serialized);
                inbox.setNextRetryAt(LocalDateTime.now());
                inbox.setErrorMessage(WAITING_MESSAGE);
            }
            inboxMapper.insert(inbox);
            return result;
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ReceiptResult retryQualityReceipt(Long tenantId, Long inboxId) {
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "procurement-event"));
        try {
            InvInboxEvent inbox = inboxMapper.selectOne(new LambdaQueryWrapper<InvInboxEvent>()
                    .eq(InvInboxEvent::getTenantId, tenantId)
                    .eq(InvInboxEvent::getId, inboxId)
                    .eq(InvInboxEvent::getConsumerName, CONSUMER)
                    .eq(InvInboxEvent::getStatus, ReceiptResult.WAITING_RECEIPT.name())
                    .le(InvInboxEvent::getNextRetryAt, LocalDateTime.now())
                    .last("FOR UPDATE"));
            if (inbox == null) {
                return ReceiptResult.IGNORED;
            }
            try {
                ReceiptResult result = applyPayload(tenantId, inbox.getEventType(), restoreQualityPayload(inbox));
                updateQualityReceipt(inbox, result, result == ReceiptResult.WAITING_RECEIPT ? WAITING_MESSAGE : null);
                return result;
            } catch (QualityConflict conflict) {
                // 质检冲突只在落库前校验阶段抛出。
                updateQualityReceipt(inbox, ReceiptResult.FAILED, conflict.getMessage());
                log.warn("仓储质检接续冲突，租户={}，收件={}，原因={}", tenantId, inboxId, conflict.getMessage());
                return ReceiptResult.FAILED;
            }
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private void updateQualityReceipt(InvInboxEvent inbox, ReceiptResult result, String reason) {
        LocalDateTime nextRetry = result == ReceiptResult.WAITING_RECEIPT ? LocalDateTime.now().plusSeconds(10) : null;
        requireUpdated(inboxMapper.update(null, new LambdaUpdateWrapper<InvInboxEvent>()
                .eq(InvInboxEvent::getTenantId, inbox.getTenantId()).eq(InvInboxEvent::getId, inbox.getId())
                .eq(InvInboxEvent::getStatus, ReceiptResult.WAITING_RECEIPT.name())
                .set(InvInboxEvent::getStatus, result.name()).set(InvInboxEvent::getErrorMessage, reason)
                .set(InvInboxEvent::getNextRetryAt, nextRetry)
                .set(result == ReceiptResult.PROCESSED, InvInboxEvent::getReceiptPayload, null)),
                "质检接续收件状态已变化");
    }

    private Map<String, Object> restoreQualityPayload(InvInboxEvent inbox) {
        String payload = inbox.getReceiptPayload();
        if ((!RELEASED.equals(inbox.getEventType()) && !REJECTED.equals(inbox.getEventType()))
                || payload == null || !sha256(payload).equals(inbox.getPayloadSha256())) {
            throw new QualityConflict("待接续质检收件的类型或原载荷摘要不一致");
        }
        try {
            return objectMapper.readValue(payload, RECEIPT_PAYLOAD);
        } catch (JsonProcessingException exception) {
            throw new QualityConflict("待接续质检收件的原载荷无法读取");
        }
    }

    /** {@inheritDoc} */
    @Override
    public InventoryViews.ReceiptStatusVO receiptStatus(Long tenantId, Long goodsReceiptLineId) {
        List<InventoryViews.MovementVO> movements = movementMapper.selectList(
                        new LambdaQueryWrapper<InvStockMovement>()
                                .eq(InvStockMovement::getTenantId, tenantId)
                                .eq(InvStockMovement::getSourceDomain, SOURCE_DOMAIN)
                                .eq(InvStockMovement::getSourceLineId, String.valueOf(goodsReceiptLineId))
                                .orderByAsc(InvStockMovement::getId))
                .stream().map(this::toMovementVO).toList();
        return InventoryViews.ReceiptStatusVO.builder()
                .goodsReceiptLineId(goodsReceiptLineId)
                .movements(movements)
                .build();
    }

    /** {@inheritDoc} */
    @Override
    public InventoryViews.BalanceVO balance(Long tenantId, String warehouseCode, String skuCode) {
        InvWarehouse warehouse = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getWarehouseCode, warehouseCode)
                .last("LIMIT 1"));
        if (warehouse == null) {
            throw new BusinessException(404, "仓库不存在");
        }
        InvStockBalance balance = balanceMapper.selectOne(new LambdaQueryWrapper<InvStockBalance>()
                .eq(InvStockBalance::getTenantId, tenantId)
                .eq(InvStockBalance::getLegalEntityCode, warehouse.getLegalEntityCode())
                .eq(InvStockBalance::getWarehouseId, warehouse.getId())
                .eq(InvStockBalance::getSkuCode, skuCode)
                .last("LIMIT 1"));
        if (balance == null) {
            return InventoryViews.BalanceVO.builder()
                    .warehouseCode(warehouseCode).skuCode(skuCode)
                    .pendingQty("0.000000").availableQty("0.000000").rejectedQty("0.000000")
                    .reservedQty("0.000000").value("0.00").avgCost("0.000000").build();
        }
        return InventoryViews.BalanceVO.builder()
                .warehouseCode(warehouseCode)
                .skuCode(skuCode)
                .pendingQty(balance.getPendingQty().toPlainString())
                .availableQty(balance.getAvailableQty().toPlainString())
                .rejectedQty(balance.getRejectedQty().toPlainString())
                .reservedQty(balance.getReservedQty().toPlainString())
                .value(balance.getValue().toPlainString())
                .avgCost(balance.getAvgCost().toPlainString())
                .build();
    }

    private ReceiptResult applyPayload(Long tenantId, String eventType, Map<String, Object> payload) {
        WarehouseReceipt receipt = readReceipt(tenantId, payload);
        if (CONFIRMED.equals(eventType)) {
            for (ReceiptLine line : receipt.lines()) {
                applyConfirmed(tenantId, receipt.warehouse().getLegalEntityCode(), receipt.warehouse(),
                        line.id(), line.skuCode(), line.quantity(), line.qualityStatus(), line.unitPrice(),
                        receipt.documentId(), receipt.currency(), receipt.businessDate());
            }
            return ReceiptResult.PROCESSED;
        }
        boolean release = RELEASED.equals(eventType);
        List<QualityTransition> transitions = planTransitions(tenantId, receipt, release);
        if (transitions == null) {
            return ReceiptResult.WAITING_RECEIPT;
        }
        for (QualityTransition transition : transitions) {
            applyTransition(tenantId, receipt, transition, release);
        }
        return ReceiptResult.PROCESSED;
    }

    private WarehouseReceipt readReceipt(Long tenantId, Map<String, Object> payload) {
        String legalEntityCode = text(payload.get("legalEntityCode"));
        String warehouseCode = text(payload.get("warehouseCode"));
        if (legalEntityCode == null || warehouseCode == null) {
            throw new BusinessException(400, "仓储事件缺少法人或仓库编码");
        }
        InvWarehouse warehouse = warehouseMapper.selectOne(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getTenantId, tenantId)
                .eq(InvWarehouse::getWarehouseCode, warehouseCode)
                .eq(InvWarehouse::getStatus, 1)
                .last("LIMIT 1"));
        if (warehouse == null) {
            throw new BusinessException(409, "仓储收货目标仓库不存在或已停用: " + warehouseCode);
        }
        if (!legalEntityCode.equals(warehouse.getLegalEntityCode())) {
            throw new BusinessException(409, "法人编码与仓库归属不一致");
        }
        List<ReceiptLine> lines = asList(payload.get("lines")).stream().map(this::readLine).toList();
        if (lines.isEmpty()) {
            throw new BusinessException(400, "仓储事件缺少收货行");
        }
        if (lines.stream().map(ReceiptLine::id).distinct().count() != lines.size()) {
            throw new QualityConflict("同一仓储事件中的收货行重复");
        }
        return new WarehouseReceipt(warehouse, text(payload.get("goodsReceiptId")),
                text(payload.get("currencyCode")), text(payload.get("businessDate")), lines);
    }

    private ReceiptLine readLine(Map<String, Object> line) {
        Long lineId = number(line.get("goodsReceiptLineId"));
        String skuCode = text(line.get("skuCode"));
        String quantityText = text(line.get("receivedQuantity"));
        if (lineId == null || lineId <= 0 || skuCode == null || quantityText == null) {
            throw new BusinessException(400, "仓储收货行缺少行 ID、SKU 或数量");
        }
        BigDecimal quantity = new BigDecimal(quantityText);
        if (quantity.signum() <= 0) {
            throw new BusinessException(400, "仓储收货数量必须为正数");
        }
        return new ReceiptLine(lineId, skuCode, quantity, text(line.get("qualityStatus")),
                parseAmount(text(line.get("unitPrice"))));
    }

    private void applyConfirmed(Long tenantId, String legalEntityCode, InvWarehouse warehouse,
                                Long lineId, String skuCode, BigDecimal quantity,
                                String qualityStatus, BigDecimal unitPrice,
                                String receiptId, String currencyCode, String businessDate) {
        String actionId = lineId + ":RECEIPT";
        if (findMovement(tenantId, actionId) != null) {
            return;
        }
        String movementType;
        if ("PASS".equals(qualityStatus)) {
            movementType = "RECEIPT_AVAILABLE";
        } else if ("FAIL".equals(qualityStatus)) {
            movementType = "RECEIPT_REJECTED";
        } else {
            movementType = "RECEIPT_PENDING";
        }
        BigDecimal value = "RECEIPT_AVAILABLE".equals(movementType)
                ? quantity.multiply(unitPrice).setScale(2, java.math.RoundingMode.HALF_UP)
                : null;
        insertMovement(tenantId, warehouse, skuCode, movementType,
                quantity, unitPrice, value, actionId, receiptId, lineId, currencyCode, businessDate);
        InvStockBalance balance = lockOrCreateBalance(tenantId, legalEntityCode, warehouse.getId(), skuCode);
        if ("RECEIPT_PENDING".equals(movementType)) {
            balance.setPendingQty(balance.getPendingQty().add(quantity));
        } else if ("RECEIPT_AVAILABLE".equals(movementType)) {
            balance.setAvailableQty(balance.getAvailableQty().add(quantity));
            balance.setValue(balance.getValue().add(value).setScale(2, java.math.RoundingMode.HALF_UP));
            updateAverageCost(balance);
        } else {
            balance.setRejectedQty(balance.getRejectedQty().add(quantity));
        }
        requireUpdated(balanceMapper.updateById(balance), "库存余额更新失败");
    }

    private List<QualityTransition> planTransitions(Long tenantId, WarehouseReceipt receipt, boolean release) {
        String action = release ? "RELEASE" : "REJECT";
        String opposite = release ? "REJECT" : "RELEASE";
        List<QualityTransition> transitions = new ArrayList<>();
        for (ReceiptLine line : receipt.lines().stream().sorted(Comparator.comparing(ReceiptLine::id)).toList()) {
            // 锁定共同的原收货行，串行化同一行的放行和拒收。
            InvStockMovement pending = lockMovement(tenantId, line.id() + ":RECEIPT");
            InvStockMovement existing = lockMovement(tenantId, line.id() + ":" + action);
            if (existing != null) {
                requireSameSource(existing, receipt, line, action);
                if (existing.getUnitCost() != null && existing.getUnitCost().compareTo(line.unitPrice()) != 0) {
                    throw new QualityConflict("相同质检动作的单价与已登记库存移动不一致");
                }
                continue;
            }
            if (pending == null) {
                return null;
            }
            requireSameSource(pending, receipt, line, "RECEIPT_PENDING");
            if (lockMovement(tenantId, line.id() + ":" + opposite) != null) {
                throw new QualityConflict("收货行已有相反的质检结果");
            }
            String currency = pending.getCurrencyCode() == null ? receipt.currency() : pending.getCurrencyCode();
            transitions.add(new QualityTransition(line, currency));
        }
        return transitions;
    }

    private void requireSameSource(InvStockMovement movement, WarehouseReceipt receipt, ReceiptLine line, String type) {
        String originalDocument = movement.getSourceDocumentId();
        String originalCurrency = movement.getCurrencyCode();
        if (!SOURCE_DOMAIN.equals(movement.getSourceDomain()) || !type.equals(movement.getMovementType())
                || !receipt.warehouse().getId().equals(movement.getWarehouseId())
                || !receipt.warehouse().getLegalEntityCode().equals(movement.getLegalEntityCode())
                || !line.skuCode().equals(movement.getSkuCode()) || !line.id().toString().equals(movement.getSourceLineId())
                || movement.getQuantity().compareTo(line.quantity()) != 0
                || originalDocument != null && !originalDocument.isBlank() && receipt.documentId() != null
                    && !Objects.equals(originalDocument, receipt.documentId())
                || originalCurrency != null && receipt.currency() != null && !originalCurrency.equals(receipt.currency())) {
            throw new QualityConflict("质检结果与原收货的状态、归属、数量或币种不一致");
        }
    }

    private void applyTransition(Long tenantId, WarehouseReceipt receipt, QualityTransition transition, boolean release) {
        var warehouse = receipt.warehouse();
        ReceiptLine line = transition.line();
        BigDecimal quantity = line.quantity();
        BigDecimal value = release ? quantity.multiply(line.unitPrice()).setScale(2, java.math.RoundingMode.HALF_UP) : null;
        String action = release ? "RELEASE" : "REJECT";
        insertMovement(tenantId, warehouse, line.skuCode(), action, quantity, line.unitPrice(), value,
                line.id() + ":" + action, receipt.documentId(), line.id(), transition.currency(), receipt.businessDate());
        InvStockBalance balance = lockOrCreateBalance(tenantId, warehouse.getLegalEntityCode(), warehouse.getId(), line.skuCode());
        if (balance.getPendingQty().compareTo(quantity) < 0) {
            throw new BusinessException(409, "待检库存不足，无法应用质检结果");
        }
        balance.setPendingQty(balance.getPendingQty().subtract(quantity));
        if (release) {
            balance.setAvailableQty(balance.getAvailableQty().add(quantity));
            balance.setValue(balance.getValue().add(value).setScale(2, java.math.RoundingMode.HALF_UP));
            updateAverageCost(balance);
        } else {
            balance.setRejectedQty(balance.getRejectedQty().add(quantity));
        }
        requireUpdated(balanceMapper.updateById(balance), "待检库存状态更新失败");
    }

    private InvStockMovement lockMovement(Long tenantId, String actionId) {
        return movementMapper.selectOne(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId).eq(InvStockMovement::getSourceActionId, actionId)
                .last("FOR UPDATE"));
    }

    private InvStockMovement findMovement(Long tenantId, String actionId) {
        return movementMapper.selectOne(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getSourceActionId, actionId)
                .last("LIMIT 1"));
    }

    private void insertMovement(Long tenantId, InvWarehouse warehouse,
                                String skuCode, String movementType, BigDecimal quantity,
                                BigDecimal unitCost, BigDecimal value, String actionId,
                                String receiptId, Long lineId, String currencyCode, String businessDate) {
        InvStockMovement movement = new InvStockMovement();
        movement.setTenantId(tenantId);
        movement.setLegalEntityCode(warehouse.getLegalEntityCode());
        movement.setWarehouseId(warehouse.getId());
        movement.setSkuCode(skuCode);
        movement.setMovementType(movementType);
        movement.setQuantity(quantity);
        movement.setUnitCost(unitCost);
        movement.setValue(value);
        movement.setMovementStatus("POSTED");
        movement.setSourceDomain(SOURCE_DOMAIN);
        movement.setSourceActionId(actionId);
        movement.setSourceDocumentId(receiptId == null ? "" : receiptId);
        movement.setSourceLineId(String.valueOf(lineId));
        movement.setBusinessDate(parseDate(businessDate));
        movement.setCurrencyCode(currencyCode);
        movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
        movementMapper.insert(movement);
        movementPublisher.publish(movement);
    }

    private InvStockBalance lockOrCreateBalance(Long tenantId, String legalEntityCode,
                                                Long warehouseId, String skuCode) {
        InvStockBalance balance = balanceMapper.selectForUpdate(
                tenantId, legalEntityCode, warehouseId, skuCode);
        if (balance != null) {
            return balance;
        }
        InvStockBalance created = new InvStockBalance();
        created.setTenantId(tenantId);
        created.setLegalEntityCode(legalEntityCode);
        created.setWarehouseId(warehouseId);
        created.setSkuCode(skuCode);
        created.setPendingQty(BigDecimal.ZERO);
        created.setAvailableQty(BigDecimal.ZERO);
        created.setRejectedQty(BigDecimal.ZERO);
        created.setReservedQty(BigDecimal.ZERO);
        created.setValue(BigDecimal.ZERO);
        created.setAvgCost(BigDecimal.ZERO);
        created.setVersion(0);
        balanceMapper.insert(created);
        return balanceMapper.selectForUpdate(tenantId, legalEntityCode, warehouseId, skuCode);
    }

    private void updateAverageCost(InvStockBalance balance) {
        if (balance.getAvailableQty().signum() == 0) {
            balance.setAvgCost(BigDecimal.ZERO);
            return;
        }
        balance.setAvgCost(balance.getValue().divide(
                balance.getAvailableQty(), 6, java.math.RoundingMode.HALF_UP));
    }

    private BigDecimal parseAmount(String value) {
        if (value == null || value.isBlank()) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(value);
    }

    private void requireUpdated(int updated, String message) {
        if (updated == 0) {
            throw new BusinessException(409, message);
        }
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
                .businessDate(movement.getBusinessDate() == null
                        ? null : movement.getBusinessDate().format(DATE_TIME))
                .build();
    }

    private String serialize(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(500, "仓储事件载荷无法序列化");
        }
    }

    private String sha256(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new BusinessException(500, "仓储事件摘要计算失败");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asList(Object value) {
        return value instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Long number(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? null : Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private LocalDateTime parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value, DATE_TIME);
        } catch (Exception exception) {
            return null;
        }
    }

    private record WarehouseReceipt(InvWarehouse warehouse, String documentId, String currency,
                                    String businessDate, List<ReceiptLine> lines) {
    }

    private record ReceiptLine(Long id, String skuCode, BigDecimal quantity, String qualityStatus, BigDecimal unitPrice) {
    }

    private record QualityTransition(ReceiptLine line, String currency) {
    }

    private static final class QualityConflict extends BusinessException {
        private static final long serialVersionUID = 1L;

        private QualityConflict(String message) {
            super(409, message);
        }
    }
}
