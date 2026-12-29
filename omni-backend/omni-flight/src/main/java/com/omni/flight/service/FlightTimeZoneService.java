package com.omni.flight.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 航空机场时区与夏令时（DST）转换服务接口。
 * <p>
 * 基于 JDK 25 原生 {@link ZoneId} 实现精准的当地时刻（LC）与 UTC 双向转换，
 * 彻底解决跨国际日期变更线航线（如 PVG→LAX）时间先后与中转衔接计算误差。
 * </p>
 *
 * @author Omni-Stack Team
 */
public interface FlightTimeZoneService {

    /**
     * 解析机场的 IANA 时区 ID（未配置机场默认回落 Asia/Shanghai）。
     *
     * @param airportCode 机场三字码
     * @return IANA 时区对象
     */
    ZoneId resolveZoneId(String airportCode);

    /**
     * 将机场当地时刻转换为 UTC LocalDateTime。
     *
     * @param airportCode 机场三字码
     * @param localTime   机场当地时刻
     * @return UTC 时刻（入参为空返回 null）
     */
    LocalDateTime lcToUtc(String airportCode, LocalDateTime localTime);

    /**
     * 将机场当地时刻转换为 UTC Instant（用于精确时长与先后比较）。
     *
     * @param airportCode 机场三字码
     * @param localTime   机场当地时刻
     * @return Instant（入参为空返回 null）
     */
    Instant lcToInstant(String airportCode, LocalDateTime localTime);

    /**
     * 将 UTC LocalDateTime 转换为机场当地时刻。
     *
     * @param airportCode 机场三字码
     * @param utcTime     UTC 时刻
     * @return 机场当地时刻
     */
    LocalDateTime utcToLc(String airportCode, LocalDateTime utcTime);

    /**
     * 计算指定当地时刻下机场的有效 UTC 偏移字符串（如 +0800、-0700，自动感知夏令时）。
     *
     * @param airportCode 机场三字码
     * @param localTime   当地时刻
     * @return 格式为 ±HHmm 的偏移字符串
     */
    String resolveOffsetString(String airportCode, LocalDateTime localTime);
}
