package com.omni.master.service.support;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.master.dto.MasterDomainEvent;
import com.omni.master.entity.MdPartner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 主数据领域事件发布器。
 * <p>伙伴主体、角色或状态发生对外可见变更时，在业务本地事务内写入 Transactional Outbox，
 * 由 {@code mqRelayHandler} 异步投递至 {@code master-domain-event}，供销售、财务等下游收敛。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MasterDomainEventPublisher {

    /** 主数据事件 Outbox Binding 名称。 */
    public static final String MASTER_DOMAIN_OUT_BINDING = "master-domain-out-0";

    /** 伙伴更新事件类型。 */
    public static final String PARTNER_UPDATED = "master.partner.updated.v1";

    /** 内部客商同步事件类型。 */
    public static final String INTERNAL_PARTNER_SYNCED = "master.partner.internal-synced.v1";

    /** 客商变更审批通过事件类型。 */
    public static final String PARTNER_APPROVED = "master.partner.approved.v1";

    /** 事件时间格式。 */
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ReliableMessageRelay reliableMessageRelay;

    /**
     * 发布伙伴更新事件（v2 信封，包含三态与黑名单、软删快照）。
     *
     * @param partner 伙伴聚合快照
     * @param roles   当前有效角色编码
     */
    public void publishPartnerUpdated(MdPartner partner, List<String> roles) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("partnerId", partner.getId());
        payload.put("partnerCode", partner.getPartnerCode());
        payload.put("partnerName", partner.getPartnerName());
        if (StringUtils.hasText(partner.getCreditCode())) {
            payload.put("creditCode", partner.getCreditCode());
        }
        payload.put("status", partner.getStatus());
        payload.put("roles", roles == null ? List.of() : List.copyOf(roles));
        payload.put("approvalStatus", partner.getApprovalStatus());
        payload.put("businessStatus", partner.getBusinessStatus());
        payload.put("blacklisted", partner.getBlacklisted() == null ? 0 : partner.getBlacklisted());
        payload.put("isInternal", partner.getIsInternal() == null ? 0 : partner.getIsInternal());
        payload.put("deleted", partner.getDeleted() == null ? 0 : partner.getDeleted());
        MasterDomainEvent event = MasterDomainEvent.builder()
                .eventId(eventId)
                .eventType(PARTNER_UPDATED)
                .eventVersion(2)
                .occurredAt(LocalDateTime.now().format(TIME_FORMATTER))
                .tenantId(partner.getTenantId())
                .producer("omni-master")
                .aggregateType("PARTNER")
                .aggregateId(partner.getId())
                .payload(Collections.unmodifiableMap(payload))
                .build();
        reliableMessageRelay.send(MASTER_DOMAIN_OUT_BINDING, event, partner.getTenantId(), eventId);
        log.info("主数据伙伴更新事件已写入 Outbox: tenantId={}, partnerId={}, eventId={}",
                partner.getTenantId(), partner.getId(), eventId);
    }

    /**
     * 发布内部客商同步事件（我方法人新建/改名/停启用联动内部客商）。
     *
     * @param partner         内部客商聚合快照
     * @param legalEntityCode 我方法人编码
     * @param legalEntityName 我方法人名称
     */
    public void publishInternalPartnerSynced(MdPartner partner, String legalEntityCode, String legalEntityName) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("partnerId", partner.getId());
        payload.put("partnerCode", partner.getPartnerCode());
        payload.put("partnerName", partner.getPartnerName());
        payload.put("linkedLegalEntityId", partner.getLinkedLegalEntityId());
        payload.put("legalEntityCode", legalEntityCode);
        payload.put("legalEntityName", legalEntityName);
        payload.put("businessStatus", partner.getBusinessStatus());
        payload.put("status", partner.getStatus());
        MasterDomainEvent event = MasterDomainEvent.builder()
                .eventId(eventId)
                .eventType(INTERNAL_PARTNER_SYNCED)
                .eventVersion(2)
                .occurredAt(LocalDateTime.now().format(TIME_FORMATTER))
                .tenantId(partner.getTenantId())
                .producer("omni-master")
                .aggregateType("PARTNER")
                .aggregateId(partner.getId())
                .payload(Collections.unmodifiableMap(payload))
                .build();
        reliableMessageRelay.send(MASTER_DOMAIN_OUT_BINDING, event, partner.getTenantId(), eventId);
        log.info("内部客商同步事件已写入 Outbox: tenantId={}, partnerId={}, legalEntityCode={}, eventId={}",
                partner.getTenantId(), partner.getId(), legalEntityCode, eventId);
    }

    /**
     * 发布客商变更审批通过事件。
     *
     * @param partner           审批后生效的伙伴快照
     * @param changeRequestNo   变更单号
     * @param processInstanceId 流程实例 ID
     */
    public void publishPartnerApproved(MdPartner partner, String changeRequestNo, String processInstanceId) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("partnerId", partner.getId());
        payload.put("partnerCode", partner.getPartnerCode());
        payload.put("partnerName", partner.getPartnerName());
        payload.put("changeRequestNo", changeRequestNo);
        if (processInstanceId != null) {
            payload.put("processInstanceId", processInstanceId);
        }
        MasterDomainEvent event = MasterDomainEvent.builder()
                .eventId(eventId)
                .eventType(PARTNER_APPROVED)
                .eventVersion(2)
                .occurredAt(LocalDateTime.now().format(TIME_FORMATTER))
                .tenantId(partner.getTenantId())
                .producer("omni-master")
                .aggregateType("PARTNER")
                .aggregateId(partner.getId())
                .payload(Collections.unmodifiableMap(payload))
                .build();
        reliableMessageRelay.send(MASTER_DOMAIN_OUT_BINDING, event, partner.getTenantId(), eventId);
        log.info("客商变更审批通过事件已写入 Outbox: tenantId={}, partnerId={}, changeRequestNo={}, eventId={}",
                partner.getTenantId(), partner.getId(), changeRequestNo, eventId);
    }
}
