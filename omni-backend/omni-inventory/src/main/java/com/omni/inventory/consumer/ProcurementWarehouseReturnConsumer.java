package com.omni.inventory.consumer;

import com.omni.common.service.observability.InboxMetrics;
import com.omni.inventory.service.InventoryReturnService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Procurement 采购退货事件消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class ProcurementWarehouseReturnConsumer {

    private final InventoryReturnService inventoryReturnService;

    /**
     * 消费采购退货请求并生成 RETURN_OUT 流水。
     *
     * @return 消息消费函数
     */
    @Bean(name = "procurementWarehouseReturnFunction")
    public Consumer<Message<Map<String, Object>>> procurementWarehouseReturnFunction() {
        return message -> {
            if (message == null || message.getPayload() == null) {
                return;
            }
            try {
                inventoryReturnService.applyEvent(message.getPayload());
                InboxMetrics.record("inventory-warehouse-return", "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record("inventory-warehouse-return", "retry");
                log.warn("采购退货事件处理失败，等待重试: {}", exception.getMessage());
                throw exception;
            }
        };
    }
}
