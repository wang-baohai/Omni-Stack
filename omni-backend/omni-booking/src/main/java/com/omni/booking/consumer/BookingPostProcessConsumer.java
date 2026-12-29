package com.omni.booking.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgEventInbox;
import com.omni.booking.entity.BkgPortalNotification;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.mapper.BkgPortalNotificationMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.security.BookingSystemScope;
import com.omni.booking.service.BookingMarketRatingService;
import com.omni.booking.service.RateEstimateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Consumer;

/**
 * 订舱领域事件异步后处理消费者（委派独立 RateEstimateService 与 BookingMarketRatingService + 门户站内通知，带 Inbox 严格幂等）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class BookingPostProcessConsumer {

    private final BkgEventInboxMapper inboxMapper;
    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgPortalNotificationMapper notificationMapper;
    private final RateEstimateService rateEstimateService;
    private final BookingMarketRatingService marketRatingService;
    private final ObjectMapper objectMapper;

    /** 注册 Spring Cloud Stream 函数式消费端（bookingPostProcessFunction-in-0） */
    @Bean
    public Consumer<String> bookingPostProcessFunction() {
        return this::consumeRawMessage;
    }

    /** 解析并消费单条订舱领域事件 */
    public void consumeRawMessage(String rawJson) {
        try {
            BookingCoreDtos.BookingDomainEvent event =
                    objectMapper.readValue(rawJson, BookingCoreDtos.BookingDomainEvent.class);
            if (event.getTenantId() == null || event.getTenantId() <= 0 || !StringUtils.hasText(event.getEventId())) {
                log.warn("忽略缺少 tenantId/eventId 的订舱后处理事件");
                return;
            }
            BookingSystemScope.runAsSystemVoid(event.getTenantId(), () -> processIdempotent(event));
        } catch (Exception ex) {
            log.error("消费订舱后处理事件失败: {}", ex.getMessage(), ex);
            throw new IllegalStateException("消费订舱后处理事件失败", ex);
        }
    }

    /**
     * 幂等执行单条订舱事件后处理（供单测与集成测试直接调用）。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean processIdempotent(BookingCoreDtos.BookingDomainEvent event) {
        Long existed = inboxMapper.selectCount(new LambdaQueryWrapper<BkgEventInbox>()
                .eq(BkgEventInbox::getTenantId, event.getTenantId())
                .eq(BkgEventInbox::getEventId, event.getEventId()));
        if (existed != null && existed > 0) {
            log.info("订舱后处理事件已消费，幂等跳过: tenantId={}, eventId={}", event.getTenantId(), event.getEventId());
            return false;
        }

        BkgEventInbox inbox = new BkgEventInbox();
        inbox.setTenantId(event.getTenantId());
        inbox.setEventId(event.getEventId());
        inbox.setEventType(event.getEventType());
        inbox.setPayloadSha256(sha256(event.toString()));
        inbox.setProcessedTime(LocalDateTime.now());
        try {
            inboxMapper.insert(inbox);
        } catch (DuplicateKeyException duplicate) {
            return false;
        }

        BkgReservation res = reservationMapper.selectById(event.getResId());
        if (res != null && !"DELETE".equalsIgnoreCase(event.getAction())) {
            List<BkgSegment> segs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                    .eq(BkgSegment::getResId, res.getId()));
            rateEstimateService.decideRate(event.getTenantId(), res, segs);
            boolean isUpdate = !"CREATE".equalsIgnoreCase(event.getAction());
            marketRatingService.refreshCustomerRatings(event.getTenantId(), res, segs, isUpdate);
        }

        if (StringUtils.hasText(event.getOwnParticipantCode())) {
            BkgPortalNotification notif = new BkgPortalNotification();
            notif.setTenantId(event.getTenantId());
            notif.setAgentCode(event.getOwnParticipantCode());
            notif.setVipCode(event.getVipParticipantCode());
            notif.setResId(event.getResId());
            notif.setAction(event.getAction());
            notif.setTitle("订舱状态更新通知 [" + event.getReservationNo() + "]");
            notif.setContent(String.format("订舱单 %s（%s-%s，运单 %s-%s）发生动作：%s",
                    event.getReservationNo(), event.getOrigin(), event.getDest(),
                    event.getAwbPrefix() != null ? event.getAwbPrefix() : "-",
                    event.getAwbNo() != null ? event.getAwbNo() : "无运单",
                    event.getAction()));
            notif.setReadFlag(0);
            notificationMapper.insert(notif);
        }
        return true;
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
