package com.omni.booking.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.entity.BkgEventInbox;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.security.BookingSystemScope;
import com.omni.booking.service.BookingChangeService;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.booking.service.impl.BookingWorkflowCoordinator;
import com.omni.booking.service.impl.PresetSpSwitchServiceImpl;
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
 * 工作流审批完成事件消费者（订阅 {@code workflow-domain-event}）。
 * <p>
 * 消费 {@code BOOKING_CHANGE} 与 {@code SPACE_PRESET_SWITCH} 两类完成事件，
 * 严格遵循显式租户上下文 + {@code bkg_event_inbox} 去重幂等。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class WorkflowCompletionConsumer {

    public static final String EVENT_WORKFLOW_COMPLETED = "workflow.process.completed.v1";

    private final BkgEventInboxMapper inboxMapper;
    private final BookingChangeService bookingChangeService;
    private final PresetSpSwitchService presetSpSwitchService;
    private final ObjectMapper objectMapper;

    /** 注册 Spring Cloud Stream 函数式消费端（workflowCompletionFunction-in-0） */
    @Bean
    public Consumer<String> workflowCompletionFunction() {
        return this::consumeRawMessage;
    }

    /** 解析并消费单条工作流完成事件 */
    public void consumeRawMessage(String rawJson) {
        try {
            InternalServiceContracts.WorkflowCompletedEvent event =
                    objectMapper.readValue(rawJson, InternalServiceContracts.WorkflowCompletedEvent.class);
            processEvent(event);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("解析工作流完成事件失败: {}", ex.getMessage(), ex);
            throw new IllegalStateException("解析工作流完成事件失败", ex);
        }
    }

    /** 幂等处理单条工作流完成事件（供单元测试与集成测试直接调用） */
    public boolean processEvent(InternalServiceContracts.WorkflowCompletedEvent event) {
        if (event == null || !EVENT_WORKFLOW_COMPLETED.equals(event.getEventType())) {
            return false;
        }
        String bizType = event.getBusinessType();
        if (!BookingWorkflowCoordinator.BUSINESS_TYPE_BOOKING_CHANGE.equals(bizType)
                && !PresetSpSwitchServiceImpl.WORKFLOW_CATEGORY.equals(bizType)) {
            return false;
        }
        if (event.getTenantId() == null || event.getTenantId() <= 0 || !StringUtils.hasText(event.getEventId())) {
            log.warn("忽略非法租户或无 eventId 的工作流完成事件: {}", event);
            return false;
        }

        return BookingSystemScope.runAsSystem(event.getTenantId(), () -> {
            Long existed = inboxMapper.selectCount(new LambdaQueryWrapper<BkgEventInbox>()
                    .eq(BkgEventInbox::getTenantId, event.getTenantId())
                    .eq(BkgEventInbox::getEventId, event.getEventId()));
            if (existed != null && existed > 0) {
                log.info("工作流完成事件已消费，幂等跳过: eventId={}", event.getEventId());
                return false;
            }

            if (PresetSpSwitchServiceImpl.WORKFLOW_CATEGORY.equals(bizType)) {
                Long presetId = parsePresetId(event.getBusinessKey());
                presetSpSwitchService.handleWorkflowCompleted(presetId, event.getResult());
            } else {
                long[] parsed = parseChangeKey(event.getBusinessKey());
                bookingChangeService.handleWorkflowCompleted(parsed[0], (int) parsed[1], event.getResult(), null);
            }

            // 业务执行成功后再登记收件箱，确保业务异常回滚后仍允许修复并重放
            BkgEventInbox inbox = new BkgEventInbox();
            inbox.setTenantId(event.getTenantId());
            inbox.setEventId(event.getEventId());
            inbox.setEventType(event.getEventType());
            inbox.setPayloadSha256(sha256(event.toString()));
            inbox.setProcessedTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException ignored) {
                // 并发重放已幂等收敛
            }
            return true;
        });
    }

    private Long parsePresetId(String businessKey) {
        String num = businessKey.startsWith("SPACE_PRESET:")
                ? businessKey.substring("SPACE_PRESET:".length()) : businessKey;
        return Long.parseLong(num.trim());
    }

    private long[] parseChangeKey(String businessKey) {
        String[] parts = businessKey.split(":");
        long changeId = Long.parseLong(parts[0].trim());
        long attempt = parts.length > 1 ? Long.parseLong(parts[1].trim()) : 1L;
        return new long[]{changeId, attempt};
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
