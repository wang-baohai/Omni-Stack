package com.omni.finance.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.service.PayrollPaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/** 消费固定工资付款审批的完成回执。 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class PayrollPaymentWorkflowConsumer {
    private static final String INBOX = "finance-payroll-payment-workflow";
    private final PayrollPaymentService payments;
    private final ObjectMapper json;

    /** 工资付款与其他审批使用独立消费组。 */
    @Bean
    public Consumer<Message<Map<String, Object>>> payrollPaymentWorkflowFunction() {
        return message -> {
            if (message == null || !PaymentApprovalIntent.PAYROLL.equals(message.getPayload().get("businessType"))) {
                return;
            }
            try {
                var event = json.convertValue(message.getPayload(), WorkflowStartClient.ProcessCompletedEvent.class);
                if (event.getTenantId() == null || event.getTenantId() <= 0) {
                    throw new IllegalArgumentException("工资付款回执需要有效租户");
                }
                ServiceIdentityContext.set(new ServiceRequestIdentity(0L, event.getTenantId(), INBOX));
                payments.complete(event);
                InboxMetrics.record(INBOX, "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record(INBOX, "retry");
                log.warn("工资付款回执暂未应用: eventId={}, reason={}", message.getPayload().get("eventId"),
                        exception.getClass().getSimpleName());
                throw exception;
            } finally {
                ServiceIdentityContext.clear();
            }
        };
    }
}
