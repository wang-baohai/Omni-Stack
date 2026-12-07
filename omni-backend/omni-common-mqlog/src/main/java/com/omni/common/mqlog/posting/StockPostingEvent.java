package com.omni.common.mqlog.posting;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** 来源服务投影需要的 C-04/C-05 事件字段。 */
public record StockPostingEvent(
        Long tenantId, String eventType, String eventId, SourceKind sourceKind,
        String sourceActionId, String postingType, String sourceDocumentId, String sourceLineId,
        String movementType, Long movementId, String financeStatus, Long voucherId,
        String failureCode, String periodCode, LocalDateTime resultTime) {

    private static final String STOCK_EVENT = "inventory.stock-movement.confirmed.v1";
    private static final String FINANCE_EVENT = "finance.posting.result.v1";
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };

    /** 可在来源服务本地核实的源单类型。 */
    public enum SourceKind {
        SALES_FULFILLMENT,
        PURCHASE_RECEIPT_LINE,
        PURCHASE_RETURN
    }

    /**
     * 从库存确认读取当前来源服务关心的事件。
     *
     * @param payload 原始 C-04
     * @param sales 当前服务是否为 Sales
     * @return 可投影的事件，无归属时为空
     */
    public static StockPostingEvent stock(Map<String, Object> payload, boolean sales) {
        if (payload == null) {
            return null;
        }
        String domain = field(payload, "sourceDomain");
        String movement = field(payload, "movementType");
        if (domain == null || movement == null) {
            return null;
        }
        String posting = switch (movement) {
            case "ISSUE" -> sales && "SALES".equals(domain) ? "SALES_COGS" : null;
            case "RETURN_IN" -> sales && "SALES".equals(domain) ? "SALES_RETURN" : null;
            case "RECEIPT_PENDING" -> !sales && "PROCUREMENT".equals(domain) ? movement : null;
            case "RELEASE", "RECEIPT_AVAILABLE" -> !sales && "PROCUREMENT".equals(domain) ? "GOODS_RECEIPT_ACCRUAL" : null;
            case "REVERSAL" -> !sales && "PROCUREMENT".equals(domain)
                    && "C-14".equals(field(payload, "postingContract")) ? "PURCHASE_RETURN" : null;
            default -> null;
        };
        if (posting == null) {
            return null;
        }
        String suppliedType = field(payload, "eventType");
        if (suppliedType != null && !STOCK_EVENT.equals(suppliedType)) {
            throw invalid("库存事件版本");
        }
        SourceKind kind = sales ? SourceKind.SALES_FULFILLMENT
                : "PURCHASE_RETURN".equals(posting) ? SourceKind.PURCHASE_RETURN : SourceKind.PURCHASE_RECEIPT_LINE;
        return new StockPostingEvent(requireId(payload, "tenantId"), STOCK_EVENT, require(payload, "eventId", 128),
                kind, require(payload, "sourceActionId", 128), posting,
                optional(payload, "sourceDocumentId", 64), optional(payload, "sourceLineId", 64),
                movement, requireId(payload, "movementId"), null, null, null, null, null);
    }

    /**
     * 从财务回执读取当前来源服务关心的事件。
     *
     * @param payload 原始 C-05
     * @param sales 当前服务是否为 Sales
     * @return 可投影的事件，无归属时为空
     */
    public static StockPostingEvent finance(Map<String, Object> payload, boolean sales) {
        if (payload == null) {
            return null;
        }
        String domain = field(payload, "sourceDomain");
        String posting = field(payload, "postingType");
        if (domain == null || posting == null) {
            return null;
        }
        SourceKind kind = switch (posting) {
            case "SALES_COGS", "SALES_RETURN" -> sales && "SALES".equals(domain)
                    ? SourceKind.SALES_FULFILLMENT : null;
            case "GOODS_RECEIPT_ACCRUAL" -> !sales && "PROCUREMENT".equals(domain)
                    ? SourceKind.PURCHASE_RECEIPT_LINE : null;
            case "PURCHASE_RETURN" -> !sales && "PROCUREMENT_RETURN".equals(domain)
                    ? SourceKind.PURCHASE_RETURN : null;
            default -> null;
        };
        if (kind == null) {
            return null;
        }
        if (!FINANCE_EVENT.equals(field(payload, "eventType"))) {
            throw invalid("财务事件版本");
        }
        String status = require(payload, "status", 16);
        boolean posted = "POSTED".equals(status);
        if (!posted && !"FAILED".equals(status)) {
            throw invalid("财务回执状态");
        }
        String period = optional(payload, "period", 7);
        if (posted && period == null) {
            throw invalid("凭证期间");
        }
        String reason = posted ? null : optional(payload, "failureCode", 500);
        try {
            if (period != null) {
                YearMonth.parse(period);
            }
            String occurredAt = require(payload, "occurredAt", 32);
            return new StockPostingEvent(requireId(payload, "tenantId"), FINANCE_EVENT, require(payload, "eventId", 128),
                    kind, require(payload, "sourceActionId", 128), posting, null, null, null, null, status,
                    posted ? requireId(payload, "voucherId") : null, reason, period,
                    LocalDateTime.parse(occurredAt.replace(' ', 'T')));
        } catch (DateTimeParseException exception) {
            throw invalid("财务回执期间或时间");
        }
    }

    /**
     * 核对重复投递是否仍为同一份投影事实。
     *
     * @param payloadJson 本域已保存载荷
     * @param json 生产序列化器
     * @return 已保存的投影事实
     */
    public StockPostingEvent restore(String payloadJson, ObjectMapper json) {
        try {
            Map<String, Object> payload = json.readValue(payloadJson, MAP_TYPE);
            boolean sales = sourceKind == SourceKind.SALES_FULFILLMENT;
            return movementId == null ? finance(payload, sales) : stock(payload, sales);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("来源投影 Inbox 无法读取", exception);
        }
    }

    /**
     * 保存原事件供去重核对和重建。
     *
     * @param payload 原始载荷
     * @param json 生产序列化器
     * @return 可持久化的 JSON
     */
    public static String encode(Map<String, Object> payload, ObjectMapper json) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("来源投影事件无法保存", exception);
        }
    }

    private static Long requireId(Map<String, Object> payload, String name) {
        String value = field(payload, name);
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) {
            throw invalid(name);
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException exception) {
            throw invalid(name);
        }
    }

    private static String require(Map<String, Object> payload, String name, int maxLength) {
        String value = optional(payload, name, maxLength);
        if (value == null) {
            throw invalid(name);
        }
        return value;
    }

    private static String optional(Map<String, Object> payload, String name, int maxLength) {
        String value = field(payload, name);
        if (value != null && value.length() > maxLength) {
            throw invalid(name);
        }
        return value;
    }

    private static String field(Map<String, Object> payload, String name) {
        Object value = payload.get(name);
        if (value instanceof Number || value instanceof String) {
            return value.toString().isBlank() ? null : value.toString();
        }
        return null;
    }

    private static BusinessException invalid(String field) {
        return new BusinessException(409, "库存过账投影事件字段无效: " + field);
    }
}
