package com.omni.booking.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.entity.BkgEventInbox;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.service.FlightQuotaInitService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 航班动态变更事件消费者单元测试（幂等去重 + 动态事件同步）。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class FlightDynamicChangeConsumerTest {

    @Mock private BkgEventInboxMapper inboxMapper;
    @Mock private FlightQuotaInitService flightQuotaInitService;
    @Spy private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private FlightDynamicChangeConsumer consumer;

    @Test
    void processEventShouldHandleOnceAndSkipDuplicateEventId() {
        BookingSpaceEnhanceDtos.FlightDynamicChangedEvent event = new BookingSpaceEnhanceDtos.FlightDynamicChangedEvent();
        event.setEventId("flt-chg-100-abc");
        event.setEventType(FlightDynamicChangeConsumer.EVENT_FLIGHT_DYNAMIC_CHANGED);
        event.setTenantId(1L);
        event.setLegId(100L);
        event.setCarrierCode("CK");
        event.setFlightNo("221");
        event.setFlightDate(LocalDate.of(2026, 6, 1));
        event.setDepAirportCode("PVG");
        event.setArrAirportCode("LAX");
        event.setFlightStatus("CANCEL");
        event.setChangeCodes(List.of("CANCEL"));

        // 首次未消费 -> 处理并写入收件箱
        when(inboxMapper.selectCount(any())).thenReturn(0L);
        assertThat(consumer.processEvent(event)).isTrue();
        verify(flightQuotaInitService).handleDynamicChangedEvent(event);
        verify(inboxMapper).insert(any(BkgEventInbox.class));

        // 重复投递 -> 幂等跳过
        when(inboxMapper.selectCount(any())).thenReturn(1L);
        assertThat(consumer.processEvent(event)).isFalse();
    }

    @Test
    void processEventShouldIgnoreOtherEventTypes() {
        BookingSpaceEnhanceDtos.FlightDynamicChangedEvent other = new BookingSpaceEnhanceDtos.FlightDynamicChangedEvent();
        other.setEventId("evt-other");
        other.setEventType("flight.other.v1");
        other.setTenantId(1L);

        assertThat(consumer.processEvent(other)).isFalse();
        verify(flightQuotaInitService, never()).handleDynamicChangedEvent(any());
    }
}
