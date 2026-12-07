package com.omni.inventory.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.inventory.entity.InvInboxEvent;
import com.omni.inventory.entity.InvStockBalance;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvWarehouse;
import com.omni.inventory.mapper.InvInboxEventMapper;
import com.omni.inventory.mapper.InvStockBalanceMapper;
import com.omni.inventory.mapper.InvStockMovementMapper;
import com.omni.inventory.mapper.InvWarehouseMapper;
import com.omni.inventory.service.InventoryReturnService;
import com.omni.inventory.service.InventoryStockMovementPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 采购退回供应商的库存出库实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryReturnServiceImpl implements InventoryReturnService {

    private static final String CONSUMER = "inventory-supplier-return";
    private static final String REQUESTED_EVENT = "procurement.supplier-return.requested.v1";
    private static final String RESULT_EVENT = "inventory.supplier-return.confirmed.v1";
    private static final String RESULT_BINDING = "inventory-supplier-return-out-0";
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final InvWarehouseMapper warehouseMapper;
    private final InvStockBalanceMapper balanceMapper;
    private final InvStockMovementMapper movementMapper;
    private final InvInboxEventMapper inboxMapper;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;
    private final InventoryStockMovementPublisher movementPublisher;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyEvent(Map<String, Object> event) {
        if (event == null) {
            return;
        }
        String eventId = text(event.get("eventId"));
        String eventType = text(event.get("eventType"));
        Long tenantId = number(event.get("tenantId"));
        if (eventId == null || eventType == null || tenantId == null || tenantId <= 0) {
            throw new BusinessException(400, "退货事件缺少事件 ID、类型或租户");
        }
        if (!REQUESTED_EVENT.equals(eventType)) {
            throw new BusinessException(400, "不支持的退货事件版本: " + eventType);
        }
        Map<String, Object> payload = asMap(event.get("payload"));
        if (payload == null) {
            throw new BusinessException(400, "退货事件缺少 payload");
        }
        String requestId = text(payload.get("requestId"));
        String returnNo = text(payload.get("returnNo"));
        String originalActionId = text(payload.get("originalReceiptActionId"));
        String receiptLineId = text(payload.get("receiptLineId"));
        String legalEntityCode = text(payload.get("legalEntityCode"));
        String warehouseCode = text(payload.get("warehouseCode"));
        String skuCode = text(payload.get("skuCode"));
        BigDecimal quantity = decimal(payload.get("quantity"));
        if (requestId == null || returnNo == null || originalActionId == null || receiptLineId == null
                || legalEntityCode == null || warehouseCode == null || skuCode == null
                || quantity == null || quantity.signum() <= 0) {
            throw new BusinessException(400, "退货事件字段不完整");
        }
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "procurement-return"));
        try {
            String payloadHash = sha256(payload);
            InvInboxEvent existing = inboxMapper.selectOne(new LambdaQueryWrapper<InvInboxEvent>()
                    .eq(InvInboxEvent::getTenantId, tenantId)
                    .eq(InvInboxEvent::getConsumerName, CONSUMER)
                    .eq(InvInboxEvent::getEventId, eventId)
                    .last("LIMIT 1"));
            if (existing != null) {
                if (!payloadHash.equals(existing.getPayloadSha256())) {
                    throw new BusinessException(409, "相同采购退货事件 ID 对应不同内容");
                }
                return;
            }
            InvStockMovement replay = findMovement(tenantId, requestId);
            if (replay != null) {
                if (!returnNo.equals(replay.getSourceDocumentId()) || !receiptLineId.equals(replay.getSourceLineId())
                        || !legalEntityCode.equals(replay.getLegalEntityCode()) || !skuCode.equals(replay.getSkuCode())
                        || replay.getWarehouseCode() != null && !warehouseCode.equals(replay.getWarehouseCode())
                        || quantity.compareTo(replay.getQuantity()) != 0) {
                    throw new BusinessException(409, "相同采购退货动作对应不同内容");
                }
                recordInbox(tenantId, eventId, eventType, requestId, payloadHash);
                return;
            }
            InvWarehouse warehouse = warehouseMapper.selectOne(
                    new LambdaQueryWrapper<InvWarehouse>()
                            .eq(InvWarehouse::getTenantId, tenantId)
                            .eq(InvWarehouse::getWarehouseCode, warehouseCode)
                            .eq(InvWarehouse::getStatus, 1)
                            .last("LIMIT 1"));
            if (warehouse == null || !legalEntityCode.equals(warehouse.getLegalEntityCode())) {
                throw new BusinessException(409, "退货仓库不存在、已停用或不属于该法人");
            }
            InvStockMovement original = receiptForReturn(
                    tenantId, warehouse, skuCode, receiptLineId, originalActionId);
            InvStockBalance balance = balanceMapper.selectForUpdate(
                    tenantId, legalEntityCode, warehouse.getId(), skuCode);
            if (balance == null || balance.getAvailableQty().compareTo(quantity) < 0) {
                throw new BusinessException(409, "可用库存不足，拒绝退货");
            }
            BigDecimal unitCost = original.getUnitCost();
            BigDecimal cost = returnValue(original, quantity);
            int remainingQuantity = balance.getAvailableQty().compareTo(quantity);
            int remainingValue = balance.getValue().compareTo(cost);
            if (remainingValue < 0 || remainingQuantity == 0 && remainingValue != 0) {
                throw new BusinessException(409, "库存剩余价值与可冲回的原收货成本不一致");
            }
            balance.setAvailableQty(balance.getAvailableQty().subtract(quantity));
            balance.setValue(balance.getValue().subtract(cost).setScale(2, RoundingMode.HALF_UP));
            if (balance.getAvailableQty().signum() == 0) {
                balance.setAvgCost(unitCost);
            } else {
                balance.setAvgCost(balance.getValue()
                        .divide(balance.getAvailableQty(), 6, RoundingMode.HALF_UP));
            }
            if (balanceMapper.updateById(balance) != 1) {
                throw new BusinessException(409, "库存余额已变更，请重试采购退货");
            }
            InvStockMovement movement = new InvStockMovement();
            movement.setTenantId(tenantId);
            movement.setLegalEntityCode(legalEntityCode);
            movement.setWarehouseId(warehouse.getId());
            movement.setSkuCode(skuCode);
            movement.setMovementType("RETURN_OUT");
            movement.setQuantity(quantity);
            movement.setUnitCost(unitCost);
            movement.setValue(cost);
            movement.setMovementStatus("POSTED");
            movement.setSourceDomain("PROCUREMENT");
            movement.setSourceActionId(requestId);
            movement.setSourceDocumentId(returnNo);
            movement.setSourceLineId(receiptLineId);
            movement.setBusinessDate(parseDate(text(payload.get("businessDate"))));
            movement.setBatchNo(original.getBatchNo());
            movementPublisher.referenceOriginal(movement, original);
            movementPublisher.preparePostingIdentity(movement, warehouse.getWarehouseCode());
            movementMapper.insert(movement);
            recordInbox(tenantId, eventId, eventType, requestId, payloadHash);
            movementPublisher.publish(movement);
            publishResult(movement, returnNo, text(payload.get("purchaseOrderLineId")));
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private InvStockMovement receiptForReturn(Long tenantId, InvWarehouse warehouse, String skuCode,
                                               String receiptLineId, String originalActionId) {
        String releasedActionId = receiptLineId + ":RELEASE";
        if (!originalActionId.equals(receiptLineId + ":RECEIPT") && !originalActionId.equals(releasedActionId)) {
            throw new BusinessException(409, "原收货动作与退货行不一致");
        }
        List<InvStockMovement> candidates = movementMapper.selectList(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getLegalEntityCode, warehouse.getLegalEntityCode())
                .eq(InvStockMovement::getWarehouseId, warehouse.getId())
                .eq(InvStockMovement::getSkuCode, skuCode)
                .eq(InvStockMovement::getSourceDomain, "PROCUREMENT")
                .eq(InvStockMovement::getSourceLineId, receiptLineId)
                .in(InvStockMovement::getSourceActionId, originalActionId, releasedActionId)
                .in(InvStockMovement::getMovementType, "RECEIPT_AVAILABLE", "RELEASE")
                .eq(InvStockMovement::getMovementStatus, "POSTED"));
        if (candidates.size() != 1 || candidates.getFirst().getUnitCost() == null
                || candidates.getFirst().getValue() == null) {
            throw new BusinessException(409, "无法确定已放行的原收货成本，拒绝退货");
        }
        return candidates.getFirst();
    }

    private BigDecimal returnValue(InvStockMovement original, BigDecimal quantity) {
        // 持有库存余额锁后，用当前读计入同一收货行已提交的退货，包括旧流水。
        List<InvStockMovement> returned = movementMapper.selectList(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, original.getTenantId())
                .eq(InvStockMovement::getLegalEntityCode, original.getLegalEntityCode())
                .eq(InvStockMovement::getWarehouseId, original.getWarehouseId())
                .eq(InvStockMovement::getSkuCode, original.getSkuCode())
                .eq(InvStockMovement::getSourceDomain, "PROCUREMENT")
                .eq(InvStockMovement::getSourceLineId, original.getSourceLineId())
                .eq(InvStockMovement::getMovementType, "RETURN_OUT")
                .last("FOR UPDATE"));
        if (returned.stream().anyMatch(item -> item.getValue() == null)) {
            throw new BusinessException(409, "历史退货缺少可核对的原成本");
        }
        BigDecimal totalQuantity = returned.stream().map(InvStockMovement::getQuantity)
                .reduce(quantity, BigDecimal::add);
        int limit = totalQuantity.compareTo(original.getQuantity());
        if (limit > 0) {
            throw new BusinessException(409, "采购退货累计数量超过原收货行已放行数量");
        }
        BigDecimal priorValue = returned.stream().map(InvStockMovement::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalValue = limit == 0 ? original.getValue()
                : totalQuantity.multiply(original.getUnitCost()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal currentValue = totalValue.subtract(priorValue);
        if (currentValue.signum() < 0 || totalValue.compareTo(original.getValue()) > 0) {
            throw new BusinessException(409, "采购退货累计价值与原收货成本不一致");
        }
        return currentValue;
    }

    private InvStockMovement findMovement(Long tenantId, String requestId) {
        return movementMapper.selectOne(new LambdaQueryWrapper<InvStockMovement>()
                .eq(InvStockMovement::getTenantId, tenantId)
                .eq(InvStockMovement::getSourceActionId, requestId)
                .eq(InvStockMovement::getMovementType, "RETURN_OUT")
                .last("LIMIT 1"));
    }

    private void recordInbox(Long tenantId, String eventId, String eventType,
                             String requestId, String payloadHash) {
        InvInboxEvent inbox = new InvInboxEvent();
        inbox.setTenantId(tenantId);
        inbox.setConsumerName(CONSUMER);
        inbox.setEventId(eventId);
        inbox.setEventType(eventType);
        inbox.setSourceActionId(requestId);
        inbox.setPayloadSha256(payloadHash);
        inbox.setStatus("PROCESSED");
        inboxMapper.insert(inbox);
    }

    private void publishResult(InvStockMovement movement, String returnNo, String purchaseOrderLineId) {
        Long tenantId = movement.getTenantId();
        String requestId = movement.getSourceActionId();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", requestId);
        payload.put("returnNo", returnNo);
        payload.put("status", "CONFIRMED");
        payload.put("movementId", movement.getId());
        payload.put("quantity", movement.getQuantity().toPlainString());
        payload.put("unitCost", movement.getUnitCost().toPlainString());
        payload.put("value", movement.getValue().toPlainString());
        payload.put("legalEntityId", movement.getLegalEntityId());
        payload.put("legalEntityCode", movement.getLegalEntityCode());
        payload.put("warehouseId", movement.getWarehouseId());
        payload.put("warehouseCode", movement.getWarehouseCode());
        payload.put("skuId", movement.getSkuId());
        payload.put("skuCode", movement.getSkuCode());
        payload.put("currencyCode", movement.getCurrencyCode());
        payload.put("sourceDocumentId", movement.getSourceDocumentId());
        payload.put("sourceLineId", movement.getSourceLineId());
        payload.put("purchaseOrderLineId", purchaseOrderLineId);
        payload.put("reversalOfMovementId", movement.getReversalOfMovementId());
        payload.put("reversalOfSourceActionId", movement.getReversalOfSourceActionId());
        payload.put("businessDate", movement.getBusinessDate().format(DATE_TIME));
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", RESULT_EVENT);
        event.put("occurredAt", LocalDateTime.now().format(DATE_TIME));
        event.put("tenantId", tenantId);
        event.put("payload", payload);
        reliableMessageRelay.send(RESULT_BINDING, event, tenantId, requestId);
    }

    private Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, item) -> result.put(String.valueOf(key), item));
        return result;
    }

    private String sha256(Map<String, Object> payload) {
        try {
            byte[] bytes = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("退货事件摘要失败", exception);
        }
    }

    private LocalDateTime parseDate(String value) {
        return value == null || value.isBlank()
                ? LocalDateTime.now() : LocalDateTime.parse(value, DATE_TIME);
    }

    private String text(Object value) {
        return value == null ? null : value.toString();
    }

    private Long number(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private BigDecimal decimal(Object value) {
        return value == null ? null : new BigDecimal(value.toString());
    }
}
