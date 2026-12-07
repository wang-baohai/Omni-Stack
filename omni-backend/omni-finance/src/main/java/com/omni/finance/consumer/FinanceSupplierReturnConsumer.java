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
 * C-14 采购退货财务消费者。
 *
 * @author Omni-Stack Team
 */
@Configuration
@RequiredArgsConstructor
@Slf4j
public class FinanceSupplierReturnConsumer {

    private final InventoryFinanceService inventoryFinanceService;

    /**
     * 消费库存采购退货结果。
     *
     * @return 消息消费函数
     */
    @Bean(name = "inventorySupplierReturnFinanceFunction")
    public Consumer<Message<Map<String, Object>>> inventorySupplierReturnFinanceFunction() {
        return message -> {
            if (message == null || message.getPayload() == null) {
                return;
            }
            try {
                inventoryFinanceService.handleSupplierReturn(message.getPayload());
                InboxMetrics.record("finance-supplier-return", "success");
            } catch (RuntimeException exception) {
                InboxMetrics.record("finance-supplier-return", "retry");
                log.warn("财务采购退货事件处理失败，等待重试: {}", exception.getMessage());
                throw exception;
            }
        };
    }
}
