package com.omni.procurement.consumer;

import com.omni.procurement.service.PurchaseReturnService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Inventory 采购退货结果消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class InventorySupplierReturnConsumer {

    private final PurchaseReturnService purchaseReturnService;

    /**
     * 消费库存退回结果并确认采购退货。
     *
     * @return 消息消费函数
     */
    @Bean(name = "inventorySupplierReturnFunction")
    public Consumer<Message<Map<String, Object>>> inventorySupplierReturnFunction() {
        return message -> {
            if (message == null || message.getPayload() == null) {
                return;
            }
            try {
                purchaseReturnService.applyInventoryResult(message.getPayload());
            } catch (RuntimeException exception) {
                log.warn("库存退回结果处理失败，等待重试: {}", exception.getMessage());
                throw exception;
            }
        };
    }
}
