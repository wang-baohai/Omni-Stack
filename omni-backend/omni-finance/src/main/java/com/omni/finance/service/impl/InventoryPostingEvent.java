package com.omni.finance.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;

import java.io.Serial;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** C-04/C-14 的收件身份、幂等摘要和来源业务字段。 */
record InventoryPostingEvent(Long tenantId, String eventId, boolean supplierReturn, String wireType,
                             Map<?, ?> payload, String rawJson, String payloadHash,
                             String legacyHash, String actionHash) {

    static final String STOCK_CONSUMER = "finance-stock-movement";
    static final String RETURN_CONSUMER = "finance-supplier-return";
    private static final String STOCK_EVENT = "inventory.stock-movement.confirmed.v1";
    private static final String RETURN_EVENT = "inventory.supplier-return.confirmed.v1";
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };
    private static final List<String> BUSINESS_FIELDS = List.of(
            "sourceDomain", "sourceActionId", "sourceDocumentId", "sourceLineId", "movementType",
            "movementId", "legalEntityCode", "legalEntityId", "skuCode", "skuId", "currencyCode",
            "warehouseCode", "warehouseId", "batchNo", "businessDate", "quantity", "unitCost", "value",
            "postingContract", "requestId", "returnNo", "status", "purchaseOrderLineId",
            "reversalOfMovementId", "reversalOfSourceActionId",
            "stocktakeId", "bookQty", "actualQty", "confirmationReason", "confirmedAt", "confirmedByUserId", "confirmedBy");

    static InventoryPostingEvent read(Map<String, Object> wire, boolean supplierReturn, ObjectMapper json) {
        Long tenantId = positiveId(wire.get("tenantId"));
        String eventId = text(wire.get("eventId"));
        if (tenantId == null || !fits(eventId, 128)) {
            throw new BusinessException(400, "财务事件缺少可核对的租户或事件 ID");
        }
        Object raw = supplierReturn ? wire.get("payload") : wire;
        Map<?, ?> payload = raw instanceof Map<?, ?> map ? map : Map.of();
        String wireType = text(wire.get("eventType"));
        String expectedType = supplierReturn ? RETURN_EVENT : STOCK_EVENT;
        Map<String, String> facts = new TreeMap<>();
        facts.put("eventType", wireType == null ? expectedType : wireType);
        for (String field : BUSINESS_FIELDS) {
            String value = text(payload.get(field));
            if (value != null) {
                facts.put(field, switch (field) {
                    case "quantity", "unitCost", "value", "bookQty", "actualQty" -> normalizedDecimal(value);
                    default -> value;
                });
            }
        }
        String domain = text(payload.get("sourceDomain"));
        String actionId = text(payload.get(supplierReturn ? "requestId" : "sourceActionId"));
        String movementType = text(payload.get("movementType"));
        List<String> action = List.of(supplierReturn ? "PROCUREMENT_RETURN" : orFallback(domain, "INVENTORY"),
                orFallback(actionId, eventId), supplierReturn ? "RETURN_OUT" : orFallback(movementType, "UNKNOWN"));
        return new InventoryPostingEvent(tenantId, eventId, supplierReturn, wireType, payload,
                encoded(json, wire), sha256(encoded(json, facts)), sha256(encoded(json, payload)),
                sha256(encoded(json, action)));
    }

    static InventoryPostingEvent restore(String rawJson, String consumerName, ObjectMapper json) {
        try {
            Map<String, Object> wire = json.readValue(rawJson, MAP_TYPE);
            if (wire == null) {
                throw new IllegalStateException("库存过账 Inbox 载荷为空");
            }
            return read(wire, RETURN_CONSUMER.equals(consumerName), json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("库存过账 Inbox 载荷无法读取", exception);
        }
    }

    static String supplierReturnActionHash(String action, ObjectMapper json) {
        return sha256(encoded(json, List.of("PROCUREMENT_RETURN", action, "RETURN_OUT")));
    }

    String consumer() {
        return supplierReturn ? RETURN_CONSUMER : STOCK_CONSUMER;
    }

    String eventType() {
        return supplierReturn ? RETURN_EVENT : STOCK_EVENT;
    }

    String sourceDomain() {
        return supplierReturn ? "PROCUREMENT_RETURN" : bounded("sourceDomain", 32, "INVENTORY");
    }

    String sourceAction() {
        return bounded(supplierReturn ? "requestId" : "sourceActionId", 128, eventId);
    }

    String movementType() {
        return supplierReturn ? "RETURN_OUT" : bounded("movementType", 32, "UNKNOWN");
    }

    boolean hasNoAccountingPosting() {
        return switch (movementType()) {
            case "RECEIPT_PENDING", "RECEIPT_REJECTED", "REJECT", "ADJUST", "TRANSFER_IN", "TRANSFER_OUT" -> true;
            default -> false;
        };
    }

    String postingType() {
        return switch (movementType()) {
            case "RECEIPT_AVAILABLE", "RELEASE" -> "GOODS_RECEIPT_ACCRUAL";
            case "ISSUE" -> "SALES_COGS";
            case "RETURN_IN" -> "SALES_RETURN";
            case "PROD_ISSUE" -> "PROD_MATERIAL_ISSUE";
            case "PROD_RETURN" -> "PROD_MATERIAL_RETURN";
            case "FG_RECEIPT" -> "FG_RECEIPT";
            case "STOCKTAKE_GAIN", "STOCKTAKE_LOSS" -> "STOCKTAKE_PENDING";
            case "RETURN_OUT" -> supplierReturn ? "PURCHASE_RETURN" : "STOCK_MOVEMENT";
            default -> "STOCK_MOVEMENT";
        };
    }

    boolean stocktake() {
        return "STOCKTAKE_GAIN".equals(movementType()) || "STOCKTAKE_LOSS".equals(movementType());
    }

    BigDecimal requireStocktakeQuantity(String name) {
        String input = field(name);
        if (!isDecimal(input)) {
            throw new Rejected("STOCKTAKE_QUANTITY_INVALID", "盘点确认数量格式无效");
        }
        BigDecimal quantity = new BigDecimal(input).stripTrailingZeros();
        if (quantity.signum() < 0 || quantity.scale() > 6
                || (long) quantity.precision() - quantity.scale() > 13) {
            throw new Rejected("STOCKTAKE_QUANTITY_INVALID", "盘点确认数量超出库存精度或范围");
        }
        return quantity.setScale(6);
    }

    BigDecimal supplierReturnQuantity() {
        String input = field("quantity");
        if (!isDecimal(input)) {
            throw new Rejected("PURCHASE_RETURN_QUANTITY_UNVERIFIED", "库存退货缺少可核对的退货数量");
        }
        BigDecimal quantity = new BigDecimal(input).stripTrailingZeros();
        if (quantity.signum() <= 0 || quantity.scale() > 6
                || (long) quantity.precision() - quantity.scale() > 13) {
            throw new Rejected("PURCHASE_RETURN_QUANTITY_UNVERIFIED", "库存退货数量超出支持的精度或范围");
        }
        return quantity.setScale(6);
    }

    LocalDateTime stocktakeConfirmedAt() {
        try {
            return LocalDateTime.parse(requireField("confirmedAt", 19), DATE_TIME);
        } catch (DateTimeParseException exception) {
            throw new Rejected("STOCKTAKE_CONFIRMATION_INVALID", "盘点事件缺少可信确认时间");
        }
    }

    void validateEnvelope() {
        if (supplierReturn ? !eventType().equals(wireType) : wireType != null && !eventType().equals(wireType)) {
            throw new Rejected("UNSUPPORTED_EVENT", "库存事件版本或绑定不匹配");
        }
        if (!(supplierReturn ? fits(field("requestId"), 128)
                : fits(field("sourceActionId"), 128) && fits(field("sourceDomain"), 32)
                    && fits(field("movementType"), 32))) {
            throw new Rejected("INVALID_SOURCE", "库存事件缺少有效的来源域、动作键或移动类型");
        }
    }

    String field(String name) {
        return text(payload.get(name));
    }

    Long requireId(String name) {
        Long id = positiveId(payload.get(name));
        if (id == null) {
            throw new Rejected("INVALID_STOCK_ID", "库存事件缺少有效的 " + name);
        }
        return id;
    }

    String requireField(String name, int maxLength) {
        String value = field(name);
        if (!fits(value, maxLength)) {
            throw new Rejected("INCOMPLETE_STOCK_FACT", "库存事件缺少有效的 " + name);
        }
        return value;
    }

    BigDecimal value() {
        String value = field("value");
        if (!isDecimal(value)) {
            throw new Rejected("INVALID_STOCK_AMOUNT", "库存事件价值需为明确的十进制金额");
        }
        BigDecimal amount = new BigDecimal(value);
        if (amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2
                || amount.compareTo(new BigDecimal("99999999999999999.99")) > 0) {
            throw new Rejected("INVALID_STOCK_AMOUNT", "库存事件价值超出过账精度或范围");
        }
        return amount;
    }

    LocalDate businessDate() {
        String date = field("businessDate");
        if (date == null) {
            throw new Rejected("MISSING_BUSINESS_DATE", "库存事件缺少实际业务日期");
        }
        try {
            if (date.length() == 10) {
                return LocalDate.parse(date);
            }
            return (date.indexOf('T') >= 0 ? LocalDateTime.parse(date)
                    : LocalDateTime.parse(date, DATE_TIME)).toLocalDate();
        } catch (DateTimeParseException exception) {
            throw new Rejected("INVALID_BUSINESS_DATE", "库存事件业务日期无法解析");
        }
    }

    String periodHint() {
        String date = field("businessDate");
        return date != null && date.length() >= 10 && date.substring(0, 7).matches("[0-9]{4}-[0-9]{2}")
                ? date.substring(0, 7) : null;
    }

    private String bounded(String name, int maxLength, String fallback) {
        String value = field(name);
        return fits(value, maxLength) ? value : fallback;
    }

    private static boolean fits(String value, int maxLength) {
        return value != null && value.length() <= maxLength;
    }

    private static String orFallback(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static String text(Object value) {
        if (value instanceof CharSequence || value instanceof Number) {
            String text = value.toString();
            return text.isBlank() ? null : text;
        }
        return null;
    }

    private static Long positiveId(Object raw) {
        String value = text(raw);
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static boolean isDecimal(String value) {
        return value != null && value.length() <= 40 && value.matches("-?[0-9]+(\\.[0-9]+)?");
    }

    private static String normalizedDecimal(String value) {
        return isDecimal(value) ? new BigDecimal(value).stripTrailingZeros().toPlainString() : value;
    }

    private static String encoded(ObjectMapper json, Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("库存事件无法保存", exception);
        }
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("缺少 SHA-256 摘要算法", exception);
        }
    }

    /** 可归属到收件的业务拒绝，代码用于回执和观测。 */
    static final class Rejected extends BusinessException {
        @Serial private static final long serialVersionUID = 1L;
        private final String failureCode;

        Rejected(String failureCode, String message) {
            super(409, message);
            this.failureCode = failureCode;
        }

        String failureCode() {
            return failureCode;
        }
    }
}
