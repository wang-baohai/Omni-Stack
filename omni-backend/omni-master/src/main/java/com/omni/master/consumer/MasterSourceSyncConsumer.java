package com.omni.master.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.master.dto.MasterRequests;
import com.omni.master.metrics.MasterPartnerMetrics;
import com.omni.master.service.MasterSourceSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * RocketMQ 主数据来源事件消费者：自动收敛 CRM 客户、SRM 供应商与采购物料至主数据中心。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class MasterSourceSyncConsumer {

    private static final Set<String> CRM_CUSTOMER_EVENTS = Set.of(
            "CRM_CUSTOMER_CREATED", "CRM_CUSTOMER_UPDATED", "CRM_CUSTOMER_DELETED",
            "crm.customer.created.v1", "crm.customer.updated.v1", "crm.customer.deleted.v1");
    private static final Set<String> SRM_SUPPLIER_EVENTS = Set.of(
            "SRM_SUPPLIER_APPROVED", "SRM_SUPPLIER_UPDATED",
            "srm.supplier.approved.v1", "srm.supplier.updated.v1",
            "srm.supplier.suspended.v1", "srm.supplier.blacklisted.v1",
            "srm.supplier.eliminated.v1");
    private static final Set<String> PROC_MATERIAL_EVENTS = Set.of(
            "PROC_MATERIAL_UPSERTED", "procurement.material.upserted.v1");

    private final MasterSourceSyncService syncService;
    private final ObjectMapper objectMapper;
    private final MasterPartnerMetrics metrics;

    /** 消费 CRM 客户域事件并同步至交易伙伴主数据。 */
    @Bean
    public Consumer<Message<String>> crmCustomerSync() {
        return message -> handleCustomerEvent(message == null ? null : message.getPayload());
    }

    /** 消费 SRM 供应商域事件并同步至交易伙伴主数据。 */
    @Bean
    public Consumer<Message<String>> srmSupplierSync() {
        return message -> handleSupplierEvent(message == null ? null : message.getPayload());
    }

    /** 消费采购物料域事件并同步至标准 SKU 主数据。 */
    @Bean
    public Consumer<Message<String>> procurementMaterialSync() {
        return message -> handleMaterialEvent(message == null ? null : message.getPayload());
    }

    /** 解析并处理 CRM 客户事件。 */
    void handleCustomerEvent(String rawPayload) {
        JsonNode root = parse(rawPayload);
        if (root == null) {
            return;
        }
        String eventType = text(root, "eventType");
        if (!CRM_CUSTOMER_EVENTS.contains(eventType)) {
            return;
        }
        Long tenantId = longValue(root, "tenantId");
        String eventId = text(root, "eventId");
        JsonNode payload = root.path("payload").isObject() ? root.path("payload") : root;
        String sourceId = firstNonBlank(text(payload, "customerId"), text(root, "aggregateId"));
        String sourceCode = firstNonBlank(text(payload, "customerNo"), "CRM-" + sourceId);
        String sourceName = firstNonBlank(text(payload, "name"), text(payload, "customerName"));
        if (!validTenantAndCore(tenantId, eventId, sourceId, sourceName)) {
            return;
        }
        MasterRequests.SourceRecord record = new MasterRequests.SourceRecord();
        record.setSourceDomain("CRM");
        record.setSourceType("CUSTOMER");
        record.setSourceId(sourceId);
        record.setSourceCode(sourceCode);
        record.setSourceName(sourceName);
        record.setPartnerType("COMPANY");
        record.setRoleCode("CUSTOMER");
        applyUpstreamIdentity(record, payload);
        if ("CRM_CUSTOMER_DELETED".equals(eventType) || "crm.customer.deleted.v1".equals(eventType)) {
            record.setDeleted(1);
        }
        boolean processed = syncService.syncSourceEvent(tenantId, eventId, record);
        if (metrics != null) {
            metrics.sync(record.getSourceDomain(), processed ? "processed" : "duplicate");
        }
    }

    /** 解析并处理 SRM 供应商事件。 */
    void handleSupplierEvent(String rawPayload) {
        JsonNode root = parse(rawPayload);
        if (root == null) {
            return;
        }
        String eventType = text(root, "eventType");
        if (!SRM_SUPPLIER_EVENTS.contains(eventType)) {
            return;
        }
        Long tenantId = longValue(root, "tenantId");
        String eventId = text(root, "eventId");
        JsonNode payload = root.path("payload").isObject() ? root.path("payload") : root;
        String sourceId = firstNonBlank(text(payload, "supplierId"), text(root, "aggregateId"));
        String sourceCode = firstNonBlank(text(payload, "supplierNo"), "SRM-" + sourceId);
        String sourceName = firstNonBlank(text(payload, "name"), text(payload, "supplierName"));
        if (!validTenantAndCore(tenantId, eventId, sourceId, sourceName)) {
            return;
        }
        MasterRequests.SourceRecord record = new MasterRequests.SourceRecord();
        record.setSourceDomain("SRM");
        record.setSourceType("SUPPLIER");
        record.setSourceId(sourceId);
        record.setSourceCode(sourceCode);
        record.setSourceName(sourceName);
        record.setPartnerType("COMPANY");
        record.setRoleCode("SUPPLIER");
        applyUpstreamIdentity(record, payload);
        boolean processed = syncService.syncSourceEvent(tenantId, eventId, record);
        if (metrics != null) {
            metrics.sync(record.getSourceDomain(), processed ? "processed" : "duplicate");
        }
    }

    /** 解析并处理采购物料事件。 */
    void handleMaterialEvent(String rawPayload) {
        JsonNode root = parse(rawPayload);
        if (root == null) {
            return;
        }
        String eventType = text(root, "eventType");
        if (!PROC_MATERIAL_EVENTS.contains(eventType)) {
            return;
        }
        Long tenantId = longValue(root, "tenantId");
        String eventId = text(root, "eventId");
        JsonNode payload = root.path("payload").isObject() ? root.path("payload") : root;
        String sourceId = firstNonBlank(text(payload, "materialId"), text(root, "aggregateId"));
        String sourceCode = firstNonBlank(text(payload, "materialCode"), "MAT-" + sourceId);
        String sourceName = firstNonBlank(text(payload, "materialName"), text(payload, "name"));
        String unit = firstNonBlank(text(payload, "unit"), "EA").toUpperCase(Locale.ROOT);
        if (!validTenantAndCore(tenantId, eventId, sourceId, sourceName)) {
            return;
        }
        MasterRequests.SourceRecord record = new MasterRequests.SourceRecord();
        record.setSourceDomain("PROCUREMENT");
        record.setSourceType("MATERIAL");
        record.setSourceId(sourceId);
        record.setSourceCode(sourceCode);
        record.setSourceName(sourceName);
        record.setUnit(unit);
        boolean processed = syncService.syncSourceEvent(tenantId, eventId, record);
        if (metrics != null) {
            metrics.sync(record.getSourceDomain(), processed ? "processed" : "duplicate");
        }
    }

    private JsonNode parse(String rawPayload) {
        if (!StringUtils.hasText(rawPayload)) {
            return null;
        }
        try {
            return objectMapper.readTree(rawPayload);
        } catch (Exception ex) {
            log.warn("无法解析主数据同步事件 JSON: {}", ex.getMessage());
            return null;
        }
    }

    private boolean validTenantAndCore(Long tenantId, String eventId, String sourceId, String sourceName) {
        if (tenantId == null || tenantId <= 0 || !StringUtils.hasText(eventId)
                || !StringUtils.hasText(sourceId) || !StringUtils.hasText(sourceName)) {
            log.warn("主数据同步事件缺少必填租户或业务字段，已忽略: tenantId={}, eventId={}, sourceId={}",
                    tenantId, eventId, sourceId);
            return false;
        }
        return true;
    }

    private String text(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (child.isMissingNode() || child.isNull()) {
            return null;
        }
        String value = child.asText();
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private Long longValue(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (child.isMissingNode() || child.isNull()) {
            return null;
        }
        if (child.isIntegralNumber()) {
            return child.longValue();
        }
        try {
            return Long.parseLong(child.asText().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (StringUtils.hasText(candidate)) {
                return candidate.trim();
            }
        }
        return null;
    }

    /** 解析上游税号/信用代码、状态与删除标记，供主数据归并优先级与停用联动使用。 */
    private void applyUpstreamIdentity(MasterRequests.SourceRecord record, JsonNode payload) {
        record.setTaxNo(firstNonBlank(text(payload, "taxNo"), text(payload, "creditCode")));
        record.setStatus(text(payload, "status"));
        Integer deleted = intValue(payload, "deleted");
        record.setDeleted(deleted == null ? 0 : deleted);
        record.setBlacklisted(intValue(payload, "blacklisted"));
    }

    private Integer intValue(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (child.isMissingNode() || child.isNull()) {
            return null;
        }
        if (child.isIntegralNumber()) {
            return child.intValue();
        }
        try {
            return Integer.parseInt(child.asText().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
