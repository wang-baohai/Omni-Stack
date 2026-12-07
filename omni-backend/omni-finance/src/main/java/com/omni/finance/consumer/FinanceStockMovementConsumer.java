package com.omni.finance.consumer;

import com.omni.common.service.observability.InboxMetrics;
import com.omni.finance.service.InventoryFinanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/**
 * C-04 库存移动财务消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class FinanceStockMovementConsumer {

    private final InventoryFinanceService inventoryFinanceService;

    /**
     * 消费库存移动事件。
     *
     * @return 消息消费函数
     */
    @Bean(name = "inventoryStockMovementFunction")
    public Consumer<Message<Map<String, Object>>> inventoryStockMovementFunction() {
        return message -> {
            if (message == null || message.getPayload() == null) {
                return;
            }
            try {
                inventoryFinanceService.handleStockMovement(message.getPayload());
                InboxMetrics.record("finance-stock-movement", "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record("finance-stock-movement", "retry");
                log.warn("财务库存移动事件处理失败，等待重试: {}", exception.getMessage());
                throw exception;
            }
        };
    }
}
