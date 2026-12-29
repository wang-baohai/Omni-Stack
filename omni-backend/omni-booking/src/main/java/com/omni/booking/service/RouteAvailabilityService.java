package com.omni.booking.service;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;
import java.util.List;

/**
 * 可用每日航班舱位、四层实时视图（v_routing_availability / v_sp_booked）与联程销售政策查询服务接口。
 *
 * @author Omni-Stack Team
 */
public interface RouteAvailabilityService {

    /** 分页查询可售每日航班与开放销售政策 */
    PageResult<BookingSpaceDtos.DailyFlightQuotaVO> pageDailyFlight(int pageNum, int pageSize,
                                                                    LocalDate startDate, LocalDate endDate,
                                                                    String depAirportCode, String arrAirportCode,
                                                                    String carrierCode, String flightNo);

    /** 分页查询 v_routing_availability 实时航线余量与订舱率 */
    PageResult<BookingSpaceEnhanceDtos.RoutingAvailabilityVO> pageRoutingAvailability(
            int pageNum, int pageSize,
            LocalDate startDate, LocalDate endDate,
            String depAirportCode, String arrAirportCode,
            String carrierCode, String flightNo,
            String salesPolicyCode, Boolean onlyOpen);

    /** 查询单航班各销售政策实时已订量（来自 v_sp_booked） */
    List<BookingSpaceEnhanceDtos.SpBookedSummaryRow> listSpBooked(
            String carrierCode, String flightNo, LocalDate flightDate,
            String depAirportCode, String arrAirportCode);

    /** 查询有效未起飞未取消可售航班 */
    List<BookingSpaceDtos.DailyFlightQuotaVO> listActiveFlights(BookingSpaceEnhanceDtos.ActiveFlightQuery query);

    /**
     * 查询多航段共同可售的销售政策代码列表。
     * 先求本地舱位开关交集；当开关 {@code SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION=false} 时，
     * 再调用 {@code omni-pricing} 取本地 ∩ 外部交集。
     */
    List<String> selectSalesPolicyCodes(BookingSpaceDtos.RouteSalesPolicyQuery query);
}
