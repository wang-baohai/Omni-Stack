package com.omni.booking.service;

import java.time.LocalDate;
import java.util.Set;

/**
 * 航空货运营销域航线与始发站管辖权限服务接口（融合营销大区/营业点/数据权限/航线主控城市/包舱豁免）。
 *
 * @author Omni-Stack Team
 */
public interface BookingPermissionService {

    /**
     * 判断当前用户是否具备指定始发站/城市的管辖权限。
     */
    boolean hasOriginAdminPermission(Long userId, String originAirportOrCity);

    /**
     * 判断当前用户是否具备指定航线（起飞站/到达站/国内外）的批舱与订舱管理权限。
     * 若命中该用户所属包舱公司的生效包舱航班，直接豁免放行。
     */
    boolean hasBookingRoutePermission(Long userId, String carrierCode, String flightNo,
                                      String depAirportCode, String arrAirportCode,
                                      String di, LocalDate flightDate);

    /**
     * 判断用户是否属于指定航班的包舱公司操作员。
     */
    boolean isCharterOperatorForFlight(Long userId, String carrierCode, String flightNo,
                                       String depAirportCode, String arrAirportCode, LocalDate flightDate);

    /**
     * 解析指定航线的主控航站/城市代码（优先取 bkg_air_route_control，缺省回退 depAirportCode）。
     */
    String resolveControlCity(String depAirportCode, String arrAirportCode, String di, LocalDate flightDate);

    /**
     * 返回用户管辖的城市/机场三字码集合（返回包含 "*" 表示全航线权限）。
     */
    Set<String> resolveAuthorizedCities(Long userId, String requiredDi);

    /**
     * 解析用户所属域标识（默认 IMI）。
     */
    String resolveUserDomain(Long userId);
}
