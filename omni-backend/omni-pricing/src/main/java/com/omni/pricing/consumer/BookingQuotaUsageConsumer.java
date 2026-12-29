package com.omni.pricing.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.security.PricingSystemScope;
import com.omni.pricing.service.AgreementQuotaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.function.Consumer;

/**
 * 订舱领域事件消费者：异步核销与回退协议考核量。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class BookingQuotaUsageConsumer {

    private final AgreementQuotaService agreementQuotaService;
    private final ObjectMapper objectMapper;

    /**
     * 注册 Spring Cloud Stream 函数式消费端（绑定 {@code bookingQuotaUsageFunction-in-0}）。
     *
     * @return 消息消费者
     */
    @Bean
    public Consumer<String> bookingQuotaUsageFunction() {
        return this::consumeMessage;
    }

    /**
     * 解析并幂等消费单条订舱考核量事件。
     *
     * @param messageJson 事件 JSON
     */
    public void consumeMessage(String messageJson) {
        try {
            PricingDtos.BookingQuotaEventPayload payload =
                    objectMapper.readValue(messageJson, PricingDtos.BookingQuotaEventPayload.class);
            if (payload.getTenantId() == null || payload.getTenantId() <= 0) {
                log.warn("忽略缺少合法 tenantId 的订舱考核量事件: eventId={}", payload.getEventId());
                return;
            }
            PricingSystemScope.runAsTenantVoid(payload.getTenantId(),
                    () -> agreementQuotaService.applyQuotaUsageIdempotent(payload));
        } catch (Exception e) {
            log.error("消费订舱考核量事件失败: {}", e.getMessage(), e);
            throw new IllegalStateException("消费订舱考核量事件失败", e);
        }
    }
}
