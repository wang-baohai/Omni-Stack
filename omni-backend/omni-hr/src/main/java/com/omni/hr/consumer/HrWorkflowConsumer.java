package com.omni.hr.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.hr.client.HrWorkflowClient;
import com.omni.hr.service.HrService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 休假审批完成事件消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
public class HrWorkflowConsumer {

    private static final String EVENT_TYPE = "workflow.process.completed.v1";
    private static final String LEAVE_TYPE = "HR_LEAVE";
    private static final Set<String> RESULTS = Set.of("APPROVED", "REJECTED", "CANCELLED");

    private final HrService hrService;
    private final ObjectMapper objectMapper;

    /**
     * 消费休假审批完成事件。
     *
     * @return 消费函数
     */
    @Bean(name = "hrWorkflowFunction")
    public Consumer<Message<Map<String, Object>>> hrWorkflowFunction() {
        return message -> {
            if (message == null || !LEAVE_TYPE.equals(message.getPayload().get("businessType"))) {
                return;
            }
            HrWorkflowClient.ProcessCompletedEvent event = objectMapper.convertValue(
                    message.getPayload(), HrWorkflowClient.ProcessCompletedEvent.class);
            if (!EVENT_TYPE.equals(event.getEventType()) || !"omni-workflow".equals(event.getProducer())
                    || event.getTenantId() == null || event.getTenantId() <= 0
                    || !StringUtils.hasText(event.getEventId()) || !StringUtils.hasText(event.getProcessInstanceId())
                    || event.getResult() == null || !RESULTS.contains(event.getResult())) {
                throw new IllegalArgumentException("休假审批回执的来源、版本、租户或结果无效");
            }
            ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                    0L, event.getTenantId(), "internal:hr:workflow", null, "ALL", Set.of(), 0L));
            try {
                hrService.handleCompletion(event);
            } finally {
                ServiceDataScopeContext.clear();
            }
        };
    }
}
