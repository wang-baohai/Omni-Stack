package com.omni.pricing.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcEventInbox;
import com.omni.pricing.mapper.PrcEventInboxMapper;
import com.omni.pricing.security.PricingSystemScope;
import com.omni.pricing.service.PricingAgreementService;
import com.omni.pricing.service.impl.PricingWorkflowCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.function.Consumer;

/**
 * 运价协议工作流完成事件消费者（订阅 {@code workflow-domain-event}）。
 * <p>
 * 消费 {@code PRICING_AGREEMENT}（发布审批）与 {@code PRICING_AGREEMENT_DELETE}（删除审批），
 * 依托 {@code prc_event_inbox} + {@code publishTime != null} 双重幂等防重。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class PricingWorkflowCompletionConsumer {

    public static final String EVENT_WORKFLOW_COMPLETED = "workflow.process.completed.v1";

    private final PrcEventInboxMapper inboxMapper;
    private final PricingAgreementService agreementService;
    private final ObjectMapper objectMapper;

    /** 注册 Spring Cloud Stream 函数式消费端（pricingWorkflowCompletionFunction-in-0） */
    @Bean
    public Consumer<String> pricingWorkflowCompletionFunction() {
        return this::consumeRawMessage;
    }

    /** 解析并消费单条工作流完成事件 */
    public void consumeRawMessage(String rawJson) {
        try {
            PricingAgreementDtos.WorkflowCompletedEvent event =
                    objectMapper.readValue(rawJson, PricingAgreementDtos.WorkflowCompletedEvent.class);
            processEvent(event);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("解析运价工作流完成事件失败: {}", ex.getMessage(), ex);
            throw new IllegalStateException("解析运价工作流完成事件失败", ex);
        }
    }

    /** 幂等处理单条运价协议审批/删除完成事件 */
    public boolean processEvent(PricingAgreementDtos.WorkflowCompletedEvent event) {
        if (event == null || !EVENT_WORKFLOW_COMPLETED.equals(event.getEventType())) {
            return false;
        }
        String bizType = event.getBusinessType();
        if (!PricingWorkflowCoordinator.BUSINESS_TYPE_AGREEMENT_PUBLISH.equals(bizType)
                && !PricingWorkflowCoordinator.BUSINESS_TYPE_AGREEMENT_DELETE.equals(bizType)) {
            return false;
        }
        if (event.getTenantId() == null || event.getTenantId() <= 0 || !StringUtils.hasText(event.getEventId())) {
            log.warn("忽略非法租户或无 eventId 的运价工作流事件: {}", event);
            return false;
        }

        return PricingSystemScope.runAsTenant(event.getTenantId(), () -> {
            Long existed = inboxMapper.selectCount(new LambdaQueryWrapper<PrcEventInbox>()
                    .eq(PrcEventInbox::getTenantId, event.getTenantId())
                    .eq(PrcEventInbox::getEventId, event.getEventId()));
            if (existed != null && existed > 0) {
                log.info("运价工作流完成事件已消费，幂等跳过: eventId={}", event.getEventId());
                return false;
            }

            long entityId = parsePrimaryId(event.getBusinessKey());
            if (PricingWorkflowCoordinator.BUSINESS_TYPE_AGREEMENT_PUBLISH.equals(bizType)) {
                agreementService.handlePublishWorkflowCompleted(entityId, event.getResult(), true);
            } else {
                agreementService.handleDeleteWorkflowCompleted(entityId, event.getResult());
            }

            PrcEventInbox inbox = new PrcEventInbox();
            inbox.setTenantId(event.getTenantId());
            inbox.setEventId(event.getEventId());
            inbox.setEventType(event.getEventType());
            inbox.setPayloadSha256(sha256(event.toString()));
            inbox.setProcessedTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException ignored) {
                // 并发重放幂等收敛
            }
            return true;
        });
    }

    private long parsePrimaryId(String businessKey) {
        String[] parts = businessKey.split(":");
        return Long.parseLong(parts[0].trim());
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
