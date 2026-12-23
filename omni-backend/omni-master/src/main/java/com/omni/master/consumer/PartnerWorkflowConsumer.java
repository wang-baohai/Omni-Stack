package com.omni.master.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.master.client.MasterWorkflowClient;
import com.omni.master.service.PartnerGovernanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/**
 * 客商变更审批完成事件入口（独立消费组 omni-master-workflow-group，按 md_sync_inbox 幂等）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class PartnerWorkflowConsumer {

    private final PartnerGovernanceService governanceService;
    private final ObjectMapper objectMapper;

    /**
     * 处理 Workflow 流程完成事件，其他业务事件由其所有者消费。
     *
     * @return 消费函数
     */
    @Bean(name = "partnerWorkflowEvent")
    public Consumer<Message<Map<String, Object>>> partnerWorkflowEvent() {
        return message -> {
            if (message == null || message.getPayload() == null) {
                return;
            }
            Map<String, Object> payload = message.getPayload();
            if (!"PARTNER_CHANGE_REQUEST".equals(payload.get("businessType"))) {
                return;
            }
            try {
                MasterWorkflowClient.ProcessCompletedEvent event = objectMapper.convertValue(
                        payload, MasterWorkflowClient.ProcessCompletedEvent.class);
                governanceService.completeWorkflow(event);
            } catch (RuntimeException exception) {
                log.warn("客商变更审批回执暂未应用: eventId={}, reason={}, message={}",
                        payload.get("eventId"), exception.getClass().getSimpleName(), exception.getMessage());
                throw exception;
            }
        };
    }
}
