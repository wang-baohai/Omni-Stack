package com.omni.procurement.consumer;

import com.omni.common.mqlog.posting.StockPostingEvent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.procurement.service.ProcStockPostingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/** 采购来源的库存与财务回执消费者。 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class ProcStockPostingConsumer {

    private final ProcStockPostingService postingService;

    /**
     * 消费 C-04 库存移动。
     *
     * @return 库存结果消费函数
     */
    @Bean
    public Consumer<Message<Map<String, Object>>> procurementStockMovementFunction() {
        return message -> receive(message.getPayload(), true);
    }

    /**
     * 消费 C-05 财务回执。
     *
     * @return 财务结果消费函数
     */
    @Bean
    public Consumer<Message<Map<String, Object>>> procurementPostingResultFunction() {
        return message -> receive(message.getPayload(), false);
    }

    private void receive(Map<String, Object> raw, boolean stock) {
        String consumer = stock ? "procurement-c04-projection" : "procurement-c05-projection";
        StockPostingEvent event = null;
        try {
            event = stock ? StockPostingEvent.stock(raw, false) : StockPostingEvent.finance(raw, false);
            if (event == null) {
                return;
            }
            ServiceIdentityContext.set(new ServiceRequestIdentity(0L, event.tenantId(), consumer));
            postingService.receive(event, raw);
            InboxMetrics.record(consumer, "success");
        } catch (RuntimeException exception) {
            InboxMetrics.record(consumer, "retry");
            log.warn("采购来源投影等待重试: consumer={}, eventId={}, action={}, reason={}", consumer,
                    event == null ? null : event.eventId(), event == null ? null : event.sourceActionId(),
                    exception.getMessage());
            throw exception;
        } finally {
            ServiceIdentityContext.clear();
        }
    }
}
