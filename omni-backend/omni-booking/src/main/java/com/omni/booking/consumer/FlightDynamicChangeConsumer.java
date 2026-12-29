package com.omni.booking.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.entity.BkgEventInbox;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.security.BookingSystemScope;
import com.omni.booking.service.FlightQuotaInitService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.function.Consumer;

/**
 * 航班动态变更事件消费者（订阅 {@code flight-domain-event} / {@code flightDynamicChangedFunction-in-0}）。
 * <p>
 * 消费 {@code omni-flight} 发出的 {@code flight.dynamic.changed.v1} Outbox 事件，
 * 通过 {@code bkg_event_inbox} 严格幂等去重，实时同步取消状态、机型变更业载重算、起降时刻更新或新航段初始化。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class FlightDynamicChangeConsumer {

    public static final String EVENT_FLIGHT_DYNAMIC_CHANGED = "flight.dynamic.changed.v1";

    private final BkgEventInboxMapper inboxMapper;
    private final FlightQuotaInitService flightQuotaInitService;
    private final ObjectMapper objectMapper;

    /** 注册 Spring Cloud Stream 消费函数（flightDynamicChangedFunction-in-0） */
    @Bean
    public Consumer<String> flightDynamicChangedFunction() {
        return this::consumeRawMessage;
    }

    /** 解析并消费单条航班动态变更事件 */
    public void consumeRawMessage(String rawJson) {
        try {
            BookingSpaceEnhanceDtos.FlightDynamicChangedEvent event =
                    objectMapper.readValue(rawJson, BookingSpaceEnhanceDtos.FlightDynamicChangedEvent.class);
            processEvent(event);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("解析航班动态变更事件失败: {}", ex.getMessage(), ex);
            throw new IllegalStateException("解析航班动态变更事件失败", ex);
        }
    }

    /** 幂等处理单条航班动态变更事件（供单测与集成测直接调用） */
    public boolean processEvent(BookingSpaceEnhanceDtos.FlightDynamicChangedEvent event) {
        if (event == null || !EVENT_FLIGHT_DYNAMIC_CHANGED.equals(event.getEventType())) {
            return false;
        }
        if (event.getTenantId() == null || event.getTenantId() <= 0 || !StringUtils.hasText(event.getEventId())) {
            log.warn("忽略非法租户或无 eventId 的航班动态变更事件: {}", event);
            return false;
        }

        return BookingSystemScope.runAsSystem(event.getTenantId(), () -> {
            Long existed = inboxMapper.selectCount(new LambdaQueryWrapper<BkgEventInbox>()
                    .eq(BkgEventInbox::getTenantId, event.getTenantId())
                    .eq(BkgEventInbox::getEventId, event.getEventId()));
            if (existed != null && existed > 0) {
                log.info("航班动态变更事件已消费，幂等跳过: eventId={}", event.getEventId());
                return false;
            }

            flightQuotaInitService.handleDynamicChangedEvent(event);

            BkgEventInbox inbox = new BkgEventInbox();
            inbox.setTenantId(event.getTenantId());
            inbox.setEventId(event.getEventId());
            inbox.setEventType(event.getEventType());
            inbox.setPayloadSha256(sha256(event.toString()));
            inbox.setProcessedTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException ignored) {
                // 并发重放已幂等收敛
            }
            return true;
        });
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
