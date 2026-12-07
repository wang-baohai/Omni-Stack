package com.omni.finance.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.service.ProjectFinanceService;
import com.omni.finance.service.ProjectPaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 项目费用核准与固定付款审批完成事件消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class ProjectFinanceWorkflowConsumer {

    private static final String EVENT_TYPE = "workflow.process.completed.v1";
    private static final Set<String> BUSINESS_TYPES = Set.of(
            "PROJECT_EXPENSE", "PROJECT_ADVANCE", "PROJECT_REIMBURSEMENT", PaymentApprovalIntent.PROJECT);

    private final ProjectFinanceService projectFinanceService;
    private final ProjectPaymentService projectPaymentService;
    private final ObjectMapper objectMapper;

    /**
     * 消费项目费用审批完成事件。
     *
     * @return 消费函数
     */
    @Bean(name = "projectFinanceWorkflowFunction")
    public Consumer<Message<Map<String, Object>>> projectFinanceWorkflowFunction() {
        return message -> {
            if (message == null || !(message.getPayload().get("businessType") instanceof String type)
                    || !BUSINESS_TYPES.contains(type)) {
                return;
            }
            boolean payment = PaymentApprovalIntent.PROJECT.equals(type);
            String binding = payment ? "finance-project-payment-workflow" : "finance-project-cost-workflow";
            try {
                WorkflowStartClient.ProcessCompletedEvent event = objectMapper.convertValue(
                        message.getPayload(), WorkflowStartClient.ProcessCompletedEvent.class);
                if (!EVENT_TYPE.equals(event.getEventType()) || !"omni-workflow".equals(event.getProducer())
                        || event.getTenantId() == null || event.getTenantId() <= 0
                        || !StringUtils.hasText(event.getProcessInstanceId())) {
                    throw new IllegalArgumentException("项目审批回执来源、版本或租户无效");
                }
                if (payment) {
                    ServiceIdentityContext.set(new ServiceRequestIdentity(0L, event.getTenantId(), binding));
                    projectPaymentService.complete(event);
                } else {
                    projectFinanceService.handleCompletion(event);
                }
                InboxMetrics.record(binding, "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record(binding, "retry");
                log.warn("项目审批回执暂未应用: eventId={}, reason={}", message.getPayload().get("eventId"),
                        exception.getClass().getSimpleName());
                throw exception;
            } finally {
                ServiceIdentityContext.clear();
            }
        };
    }
}
