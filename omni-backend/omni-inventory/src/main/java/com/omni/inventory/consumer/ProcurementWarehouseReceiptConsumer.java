package com.omni.inventory.consumer;

import com.omni.common.service.observability.InboxMetrics;
import com.omni.inventory.service.InventoryReceiptService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Procurement 仓储收货事件消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class ProcurementWarehouseReceiptConsumer {

    private final InventoryReceiptService inventoryReceiptService;

    /**
     * 消费普通仓储收货、放行与拒收事件。
     *
     * @return 消息消费函数
     */
    @Bean(name = "procurementWarehouseReceiptFunction")
    public Consumer<Message<Map<String, Object>>> procurementWarehouseReceiptFunction() {
        return message -> {
            if (message == null || message.getPayload() == null) {
                return;
            }
            try {
                var result = inventoryReceiptService.applyEvent(message.getPayload());
                InboxMetrics.record("inventory-warehouse-receipt", switch (result) {
                    case WAITING_RECEIPT -> "waiting_receipt";
                    case FAILED -> "failed";
                    default -> "success";
                });
            } catch (RuntimeException exception) {
                InboxMetrics.record("inventory-warehouse-receipt", "retry");
                log.warn("仓储收货事件处理失败，等待重试: {}", exception.getMessage());
                throw exception;
            }
        };
    }
}
