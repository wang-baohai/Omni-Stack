package com.omni.flight.service.impl;

import com.omni.flight.entity.FltAirport;
import com.omni.flight.mapper.FltAirportMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 机场时区与夏令时（DST）转换单元测试：验证跨国际日期变更线（PVG→LAX）冬/夏令时精准换算。
 */
@ExtendWith(MockitoExtension.class)
class FlightTimeZoneServiceImplTest {

    @Mock
    private FltAirportMapper airportMapper;

    @InjectMocks
    private FlightTimeZoneServiceImpl service;

    @Test
    void shouldConvertCrossDatelinePvgToLaxInWinterAndSummerDst() {
        FltAirport pvg = new FltAirport();
        pvg.setAirportCode("PVG");
        pvg.setIanaTimezone("Asia/Shanghai");
        FltAirport lax = new FltAirport();
        lax.setAirportCode("LAX");
        lax.setIanaTimezone("America/Los_Angeles");

        when(airportMapper.selectOne(any())).thenReturn(pvg, lax, pvg, lax, lax, lax);

        // 冬季标准时间（UTC-8）：PVG 2026-01-15 13:00 (UTC 05:00) -> LAX 2026-01-15 08:30 (UTC 16:30) = 11h30m = 690 min
        // 注意当地到达时间 08:30 早于当地起飞时间 13:00，但 UTC 严格晚 690 分钟！
        Instant depWinter = service.lcToInstant("PVG", LocalDateTime.of(2026, 1, 15, 13, 0));
        Instant arrWinter = service.lcToInstant("LAX", LocalDateTime.of(2026, 1, 15, 8, 30));
        assertThat(arrWinter).isAfter(depWinter);
        assertThat(Duration.between(depWinter, arrWinter).toMinutes()).isEqualTo(690L);

        // 夏季夏令时（UTC-7）：PVG 2026-07-15 13:00 (UTC 05:00) -> LAX 2026-07-15 09:30 (UTC 16:30) = 690 min
        Instant depSummer = service.lcToInstant("PVG", LocalDateTime.of(2026, 7, 15, 13, 0));
        Instant arrSummer = service.lcToInstant("LAX", LocalDateTime.of(2026, 7, 15, 9, 30));
        assertThat(Duration.between(depSummer, arrSummer).toMinutes()).isEqualTo(690L);

        assertThat(service.resolveOffsetString("LAX", LocalDateTime.of(2026, 1, 15, 8, 30))).isEqualTo("-0800");
        assertThat(service.resolveOffsetString("LAX", LocalDateTime.of(2026, 7, 15, 9, 30))).isEqualTo("-0700");
    }
}
