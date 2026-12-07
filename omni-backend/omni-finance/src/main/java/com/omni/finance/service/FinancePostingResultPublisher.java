package com.omni.finance.service;

import com.omni.common.core.mq.ReliableMessageRelay;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * C-05 过账结果发布。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class FinancePostingResultPublisher {

    private static final String BINDING = "finance-posting-result-out-0";

    private final ReliableMessageRelay reliableMessageRelay;

    /**
     * 发布过账成功结果。
     *
     * @param tenantId 租户 ID
     * @param sourceDomain 来源域
     * @param sourceActionId 来源动作
     * @param postingType 过账类型
     * @param voucherId 凭证 ID
     * @param period 期间
     */
    public void posted(Long tenantId, String sourceDomain, String sourceActionId,
                       String postingType, Long voucherId, String period) {
        send(tenantId, sourceDomain, sourceActionId, postingType, voucherId, null, period, "POSTED");
    }

    /**
     * 发布过账失败结果。
     *
     * @param tenantId 租户 ID
     * @param sourceDomain 来源域
     * @param sourceActionId 来源动作
     * @param postingType 过账类型
     * @param failureCode 失败原因
     * @param period 期间
     */
    public void failed(Long tenantId, String sourceDomain, String sourceActionId,
                       String postingType, String failureCode, String period) {
        send(tenantId, sourceDomain, sourceActionId, postingType, null, failureCode, period, "FAILED");
    }

    private void send(Long tenantId, String sourceDomain, String sourceActionId,
                      String postingType, Long voucherId, String failureCode,
                      String period, String status) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", "finance.posting.result.v1");
        event.put("occurredAt", LocalDateTime.now().toString());
        event.put("tenantId", tenantId);
        event.put("sourceDomain", sourceDomain);
        event.put("sourceActionId", sourceActionId);
        event.put("postingType", postingType);
        event.put("voucherId", voucherId);
        event.put("failureCode", failureCode);
        event.put("period", period);
        event.put("status", status);
        String messageKey = sourceDomain + ":" + sourceActionId + ":" + postingType;
        if (messageKey.length() > 128) {
            messageKey = "posting:" + UUID.nameUUIDFromBytes(messageKey.getBytes(StandardCharsets.UTF_8));
        }
        reliableMessageRelay.send(BINDING, event, tenantId, messageKey);
    }
}
