package com.omni.finance.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.workflow.StocktakeResolutionIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.finance.dto.StocktakeResolutionDtos;
import com.omni.finance.service.StocktakeResolutionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/** 处理独立盘点审批模型的 Workflow 完成回执。 */
@Configuration
@Slf4j
@RequiredArgsConstructor
public class StocktakeResolutionWorkflowConsumer {

    private static final String INBOX = "finance-stocktake-resolution-workflow";
    private final StocktakeResolutionService resolutions;
    private final ObjectMapper json;

    /** 盘点审批与其他业务使用独立消费组。 */
    @Bean
    public Consumer<Message<Map<String, Object>>> stocktakeResolutionWorkflowFunction() {
        return message -> {
            if (message == null || !StocktakeResolutionIntent.BUSINESS_TYPE.equals(message.getPayload().get("businessType"))) {
                return;
            }
            try {
                var event = json.convertValue(message.getPayload(), StocktakeResolutionDtos.Completion.class);
                if (event.tenantId() == null || event.tenantId() <= 0) {
                    throw new IllegalArgumentException("盘点处置审批回执缺少有效租户");
                }
                ServiceIdentityContext.set(new ServiceRequestIdentity(0L, event.tenantId(), INBOX));
                resolutions.complete(event);
                InboxMetrics.record(INBOX, "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record(INBOX, "retry");
                log.warn("盘点处置审批回执暂未应用: eventId={}, reason={}",
                        message.getPayload().get("eventId"), exception.getClass().getSimpleName());
                throw exception;
            } finally {
                ServiceIdentityContext.clear();
            }
        };
    }
}
