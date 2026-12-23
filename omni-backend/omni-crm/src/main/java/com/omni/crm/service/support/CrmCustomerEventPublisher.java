package com.omni.crm.service.support;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.crm.dto.DomainEventEnvelope;
import com.omni.crm.entity.CrmCustomer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * CRM 客户主数据事件发布器。
 * <p>统一 {@link com.omni.crm.service.impl.CustomerServiceImpl} 与
 * {@link com.omni.crm.service.impl.LeadServiceImpl} 的客户同步事件载荷契约，
 * 供 {@code omni-master} 收敛交易伙伴；事件通过 Transactional Outbox 与业务写库同事务投递。</p>
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class CrmCustomerEventPublisher {

    /** 客户主数据 Outbox Binding 名称。 */
    public static final String CRM_DOMAIN_OUT_BINDING = "crm-domain-out-0";

    private final ReliableMessageRelay reliableMessageRelay;

    /**
     * 发布客户主数据同步事件。
     *
     * @param customer  已落库的客户聚合快照
     * @param eventType 事件类型，如 {@code CRM_CUSTOMER_CREATED}
     */
    public void publish(CrmCustomer customer, String eventType) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("customerId", customer.getId());
        payload.put("customerNo", customer.getCustomerNo());
        payload.put("name", customer.getName());
        String taxNo = CrmCreditCodeNormalizer.normalize(customer.getCreditCode());
        if (taxNo != null) {
            payload.put("taxNo", taxNo);
        }
        payload.put("status", customer.getStatus());
        payload.put("deleted", customer.getDeleted() == null ? 0 : customer.getDeleted());
        payload.put("blacklisted", customer.getBlacklisted() == null ? 0 : customer.getBlacklisted());
        DomainEventEnvelope envelope = DomainEventEnvelope.builder()
                .eventId(eventId)
                .eventType(eventType)
                .occurredAt(LocalDateTime.now())
                .tenantId(customer.getTenantId())
                .producer("omni-crm")
                .aggregateType("CUSTOMER")
                .aggregateId(customer.getId())
                .aggregateVersion(customer.getVersion())
                .actorUserId(ServiceIdentityContext.require().userId())
                .payload(Collections.unmodifiableMap(payload))
                .build();
        reliableMessageRelay.send(CRM_DOMAIN_OUT_BINDING, envelope, customer.getTenantId(), eventId);
    }
}
