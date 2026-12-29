package com.omni.booking.mapper;

import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * MySQL 8 四层可用性视图族（v_routing_availability / v_sp_booked）显式多租户查询 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface RoutingAvailabilityViewMapper {

    /**
     * 按条件查询 v_routing_availability 实时航线余量明细（显式 tenant_id 过滤）。
     */
    @Select("""
            <script>
            SELECT
              flight_quota_id AS flightQuotaId,
              dynamic_leg_id AS dynamicLegId,
              carrier_code AS carrierCode,
              flight_no AS flightNo,
              flight_date AS flightDate,
              dep_airport_code AS depAirportCode,
              arr_airport_code AS arrAirportCode,
              actype,
              flight_category AS flightCategory,
              di,
              plan_dep_time_lc AS planDepTimeLc,
              plan_arr_time_lc AS planArrTimeLc,
              flight_status AS flightStatus,
              apply_type AS applyType,
              sales_policy_code AS salesPolicyCode,
              sp_sale_status AS spSaleStatus,
              effective_sale_start AS effectiveSaleStart,
              booking_deadline AS bookingDeadline,
              flight_total_weight AS flightTotalWeight,
              flight_total_volume AS flightTotalVolume,
              flight_req_weight AS flightReqWeight,
              flight_req_volume AS flightReqVolume,
              flight_cfm_weight AS flightCfmWeight,
              flight_cfm_volume AS flightCfmVolume,
              flight_remain_weight AS flightRemainWeight,
              flight_remain_volume AS flightRemainVolume,
              sp_req_weight AS spReqWeight,
              sp_req_volume AS spReqVolume,
              sp_cfm_weight AS spCfmWeight,
              sp_cfm_volume AS spCfmVolume,
              realtime_booked_rate_weight AS realtimeBookedRateWeight,
              realtime_booked_rate_volume AS realtimeBookedRateVolume
            FROM v_routing_availability
            WHERE tenant_id = #{tenantId}
            <if test="startDate != null"> AND flight_date &gt;= #{startDate} </if>
            <if test="endDate != null"> AND flight_date &lt;= #{endDate} </if>
            <if test="depAirportCode != null and depAirportCode != ''"> AND dep_airport_code = #{depAirportCode} </if>
            <if test="arrAirportCode != null and arrAirportCode != ''"> AND arr_airport_code = #{arrAirportCode} </if>
            <if test="carrierCode != null and carrierCode != ''"> AND carrier_code = #{carrierCode} </if>
            <if test="flightNo != null and flightNo != ''"> AND flight_no LIKE CONCAT('%', #{flightNo}, '%') </if>
            <if test="salesPolicyCode != null and salesPolicyCode != ''"> AND sales_policy_code = #{salesPolicyCode} </if>
            <if test="onlyOpen != null and onlyOpen"> AND sp_sale_status = 'OPEN' </if>
            ORDER BY flight_date ASC, plan_dep_time_lc ASC, sales_policy_code ASC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<BookingSpaceEnhanceDtos.RoutingAvailabilityRow> selectAvailabilityRows(
            @Param("tenantId") Long tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("depAirportCode") String depAirportCode,
            @Param("arrAirportCode") String arrAirportCode,
            @Param("carrierCode") String carrierCode,
            @Param("flightNo") String flightNo,
            @Param("salesPolicyCode") String salesPolicyCode,
            @Param("onlyOpen") Boolean onlyOpen,
            @Param("offset") int offset,
            @Param("limit") int limit);

    /**
     * 统计 v_routing_availability 满足条件的总行数（显式 tenant_id 过滤）。
     */
    @Select("""
            <script>
            SELECT COUNT(1)
            FROM v_routing_availability
            WHERE tenant_id = #{tenantId}
            <if test="startDate != null"> AND flight_date &gt;= #{startDate} </if>
            <if test="endDate != null"> AND flight_date &lt;= #{endDate} </if>
            <if test="depAirportCode != null and depAirportCode != ''"> AND dep_airport_code = #{depAirportCode} </if>
            <if test="arrAirportCode != null and arrAirportCode != ''"> AND arr_airport_code = #{arrAirportCode} </if>
            <if test="carrierCode != null and carrierCode != ''"> AND carrier_code = #{carrierCode} </if>
            <if test="flightNo != null and flightNo != ''"> AND flight_no LIKE CONCAT('%', #{flightNo}, '%') </if>
            <if test="salesPolicyCode != null and salesPolicyCode != ''"> AND sales_policy_code = #{salesPolicyCode} </if>
            <if test="onlyOpen != null and onlyOpen"> AND sp_sale_status = 'OPEN' </if>
            </script>
            """)
    long countAvailabilityRows(
            @Param("tenantId") Long tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("depAirportCode") String depAirportCode,
            @Param("arrAirportCode") String arrAirportCode,
            @Param("carrierCode") String carrierCode,
            @Param("flightNo") String flightNo,
            @Param("salesPolicyCode") String salesPolicyCode,
            @Param("onlyOpen") Boolean onlyOpen);

    /**
     * 查询单航班各政策实时已订量（来自 v_sp_booked，含 GREATEST(父CFM, SUM(子SS)) 聚合）。
     */
    @Select("""
            SELECT
              carrier_code AS carrierCode,
              flight_no AS flightNo,
              flight_date AS flightDate,
              dep_airport_code AS depAirportCode,
              arr_airport_code AS arrAirportCode,
              sales_policy_code AS salesPolicyCode,
              sp_req_weight AS spReqWeight,
              sp_req_volume AS spReqVolume,
              sp_cfm_weight AS spCfmWeight,
              sp_cfm_volume AS spCfmVolume
            FROM v_sp_booked
            WHERE tenant_id = #{tenantId}
              AND carrier_code = #{carrierCode}
              AND flight_no = #{flightNo}
              AND flight_date = #{flightDate}
              AND dep_airport_code = #{depAirportCode}
              AND arr_airport_code = #{arrAirportCode}
            """)
    List<BookingSpaceEnhanceDtos.SpBookedSummaryRow> selectSpBookedByFlight(
            @Param("tenantId") Long tenantId,
            @Param("carrierCode") String carrierCode,
            @Param("flightNo") String flightNo,
            @Param("flightDate") LocalDate flightDate,
            @Param("depAirportCode") String depAirportCode,
            @Param("arrAirportCode") String arrAirportCode);
}
