package com.omni.finance.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.service.SupplierPaymentApprovalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/** 供应商付款审批完成事件入口。 */
@Configuration
@Slf4j
@RequiredArgsConstructor
public class SupplierPaymentWorkflowConsumer {

    private static final String INBOX = "finance-supplier-payment-workflow";

    private final SupplierPaymentApprovalService approvalService;
    private final ObjectMapper objectMapper;

    /**
     * 处理供应商付款事件，其他业务事件由其所有者消费。
     *
     * @return 消费函数
     */
    @Bean(name = "supplierPaymentWorkflowFunction")
    public Consumer<Message<Map<String, Object>>> supplierPaymentWorkflowFunction() {
        return message -> {
            if (message == null || !PaymentApprovalIntent.SUPPLIER.equals(message.getPayload().get("businessType"))) {
                return;
            }
            try {
                WorkflowStartClient.ProcessCompletedEvent event = objectMapper.convertValue(
                        message.getPayload(), WorkflowStartClient.ProcessCompletedEvent.class);
                if (event.getTenantId() == null || event.getTenantId() <= 0) {
                    throw new IllegalArgumentException("供应商付款审批回执缺少有效租户");
                }
                ServiceIdentityContext.set(new ServiceRequestIdentity(0L, event.getTenantId(), INBOX));
                approvalService.complete(event);
                InboxMetrics.record(INBOX, "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record(INBOX, "retry");
                log.warn("供应商付款审批回执暂未应用: eventId={}, reason={}",
                        message.getPayload().get("eventId"), exception.getClass().getSimpleName());
                throw exception;
            } finally {
                ServiceIdentityContext.clear();
            }
        };
    }
}
