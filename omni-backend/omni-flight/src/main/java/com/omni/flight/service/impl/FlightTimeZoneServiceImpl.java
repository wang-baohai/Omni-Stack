package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.service.FlightTimeZoneService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Map;

/**
 * 航空机场时区与夏令时转换服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightTimeZoneServiceImpl implements FlightTimeZoneService {

    /** 默认兜底时区（北京时间） */
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    /** 常见国际机场兜底时区（当单测或新租户未配置机场时区时使用） */
    private static final Map<String, String> FALLBACK_AIRPORT_ZONES = Map.ofEntries(
            Map.entry("PVG", "Asia/Shanghai"),
            Map.entry("SHA", "Asia/Shanghai"),
            Map.entry("PEK", "Asia/Shanghai"),
            Map.entry("PKX", "Asia/Shanghai"),
            Map.entry("CAN", "Asia/Shanghai"),
            Map.entry("HGH", "Asia/Shanghai"),
            Map.entry("NKG", "Asia/Shanghai"),
            Map.entry("CKG", "Asia/Shanghai"),
            Map.entry("LAX", "America/Los_Angeles"),
            Map.entry("SFO", "America/Los_Angeles"),
            Map.entry("ORD", "America/Chicago"),
            Map.entry("JFK", "America/New_York"),
            Map.entry("YYZ", "America/Toronto"),
            Map.entry("FRA", "Europe/Berlin"),
            Map.entry("AMS", "Europe/Amsterdam"),
            Map.entry("LHR", "Europe/London"),
            Map.entry("NRT", "Asia/Tokyo"),
            Map.entry("HND", "Asia/Tokyo"),
            Map.entry("ICN", "Asia/Seoul"),
            Map.entry("SIN", "Asia/Singapore")
    );

    private final FltAirportMapper airportMapper;

    /** {@inheritDoc} */
    @Override
    public ZoneId resolveZoneId(String airportCode) {
        if (!StringUtils.hasText(airportCode)) {
            return DEFAULT_ZONE;
        }
        String code = airportCode.trim().toUpperCase(Locale.ROOT);
        FltAirport airport = airportMapper.selectOne(new LambdaQueryWrapper<FltAirport>()
                .eq(FltAirport::getAirportCode, code)
                .last("LIMIT 1"));
        if (airport != null && StringUtils.hasText(airport.getIanaTimezone())) {
            try {
                return ZoneId.of(airport.getIanaTimezone().trim());
            } catch (Exception ex) {
                log.warn("机场 {} 配置了无效 IANA 时区 {}，回退至偏移分钟或默认时区", code, airport.getIanaTimezone());
            }
        }
        if (airport != null && airport.getUtcOffsetMinutes() != null) {
            return ZoneOffset.ofTotalSeconds(airport.getUtcOffsetMinutes() * 60);
        }
        String fallback = FALLBACK_AIRPORT_ZONES.get(code);
        return fallback != null ? ZoneId.of(fallback) : DEFAULT_ZONE;
    }

    /** {@inheritDoc} */
    @Override
    public LocalDateTime lcToUtc(String airportCode, LocalDateTime localTime) {
        if (localTime == null) {
            return null;
        }
        Instant instant = lcToInstant(airportCode, localTime);
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /** {@inheritDoc} */
    @Override
    public Instant lcToInstant(String airportCode, LocalDateTime localTime) {
        if (localTime == null) {
            return null;
        }
        ZoneId zoneId = resolveZoneId(airportCode);
        return ZonedDateTime.of(localTime, zoneId).toInstant();
    }

    /** {@inheritDoc} */
    @Override
    public LocalDateTime utcToLc(String airportCode, LocalDateTime utcTime) {
        if (utcTime == null) {
            return null;
        }
        ZoneId zoneId = resolveZoneId(airportCode);
        return ZonedDateTime.of(utcTime, ZoneOffset.UTC).withZoneSameInstant(zoneId).toLocalDateTime();
    }

    /** {@inheritDoc} */
    @Override
    public String resolveOffsetString(String airportCode, LocalDateTime localTime) {
        ZoneId zoneId = resolveZoneId(airportCode);
        LocalDateTime ref = localTime != null ? localTime : LocalDateTime.now();
        ZoneOffset offset = ZonedDateTime.of(ref, zoneId).getOffset();
        int totalSeconds = offset.getTotalSeconds();
        char sign = totalSeconds >= 0 ? '+' : '-';
        int absSeconds = Math.abs(totalSeconds);
        int hours = absSeconds / 3600;
        int minutes = (absSeconds % 3600) / 60;
        return String.format("%c%02d%02d", sign, hours, minutes);
    }
}
