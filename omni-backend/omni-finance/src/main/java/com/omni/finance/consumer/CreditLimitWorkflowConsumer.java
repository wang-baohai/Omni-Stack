package com.omni.finance.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.CreditLimitRequestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.function.Consumer;

/**
 * 信控额度/临时额度审批完成事件入口。
 *
 * @author Omni-Stack Team
 */
@Configuration
@Slf4j
@RequiredArgsConstructor
public class CreditLimitWorkflowConsumer {

    private static final String INBOX = "finance-credit-limit-workflow";
    private static final String BUSINESS_TYPE = "CREDIT_LIMIT_REQUEST";
    private static final String EVENT_TYPE = "workflow.process.completed.v1";
    private static final String PRODUCER = "omni-workflow";

    private final CreditLimitRequestService creditLimitRequestService;
    private final ObjectMapper objectMapper;

    /**
     * 处理信控额度审批完成事件，其他业务类型事件由各自消费者处理。
     *
     * @return 消费函数
     */
    @Bean(name = "creditLimitWorkflowFunction")
    public Consumer<Message<Map<String, Object>>> creditLimitWorkflowFunction() {
        return message -> {
            if (message == null || message.getPayload() == null
                    || !BUSINESS_TYPE.equals(message.getPayload().get("businessType"))) {
                return;
            }
            try {
                WorkflowStartClient.ProcessCompletedEvent event = objectMapper.convertValue(
                        message.getPayload(), WorkflowStartClient.ProcessCompletedEvent.class);
                if (!EVENT_TYPE.equals(event.getEventType())
                        || !PRODUCER.equals(event.getProducer())
                        || !StringUtils.hasText(event.getEventId())) {
                    log.warn("信控额度审批回调事件信封校验未通过，已拒绝: eventId={}, eventType={}, producer={}",
                            event.getEventId(), event.getEventType(), event.getProducer());
                    InboxMetrics.record(INBOX, "rejected");
                    return;
                }
                if (event.getTenantId() == null || event.getTenantId() <= 0) {
                    throw new IllegalArgumentException("信控额度审批回调缺少有效租户");
                }
                FinanceSystemScope.runAsSystem(event.getTenantId(), INBOX,
                        () -> creditLimitRequestService.complete(event));
                InboxMetrics.record(INBOX, "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record(INBOX, "retry");
                log.warn("信控额度审批回调暂未应用: eventId={}, reason={}",
                        message.getPayload().get("eventId"), exception.getClass().getSimpleName());
                throw exception;
            }
        };
    }
}
