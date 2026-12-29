package com.omni.booking.validation;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 航班起飞时间守卫（全服务唯一收口所有“航班是否已起飞”、自然日修改窗口及改单 fail-closed 校验）。
 * <p>
 * 当租户开关 {@code SPC_BOOKING_FLIGHT_DEP_SS=true} 时，直接按未起飞放行，不再查询动态航班。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class FlightDepartureGuard {

    private final BookingConfigFlagService configFlagService;
    private final FlightInternalClient flightInternalClient;

    /** 判断航班是否已起飞 */
    public boolean isFlightDeparted(Long tenantId, String carrierCode, String flightNo,
                                    LocalDate flightDate, String depAirportCode, String arrAirportCode) {
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)) {
            return false;
        }
        InternalServiceContracts.DynamicLegDTO leg = loadDynamicLeg(
                tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        if (leg == null) {
            return false;
        }
        if ("DEPARTED".equalsIgnoreCase(leg.getFlightStatus())) {
            return true;
        }
        LocalDateTime depRef = leg.getRealDepTimeLc() != null ? leg.getRealDepTimeLc() : leg.getPlanDepTimeLc();
        return depRef != null && !depRef.isAfter(LocalDateTime.now());
    }

    /**
     * 改单提交专用 fail-closed 起飞判定：若动态航班不存在且 {@code flightDate <= today}，保守按已起飞拦截。
     */
    public boolean isFlightDepartedFailClosed(Long tenantId, String carrierCode, String flightNo,
                                              LocalDate flightDate, String depAirportCode, String arrAirportCode) {
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)) {
            return false;
        }
        InternalServiceContracts.DynamicLegDTO leg = loadDynamicLeg(
                tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        if (leg == null) {
            return flightDate != null && !flightDate.isAfter(LocalDate.now());
        }
        if ("DEPARTED".equalsIgnoreCase(leg.getFlightStatus())) {
            return true;
        }
        LocalDateTime depRef = leg.getRealDepTimeLc() != null ? leg.getRealDepTimeLc() : leg.getPlanDepTimeLc();
        return depRef != null && !depRef.isAfter(LocalDateTime.now());
    }

    /** 判断航班起飞是否已超过指定小时数 */
    public boolean isDepartedOverHours(Long tenantId, String carrierCode, String flightNo,
                                       LocalDate flightDate, String depAirportCode, String arrAirportCode,
                                       long hours) {
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)) {
            return false;
        }
        InternalServiceContracts.DynamicLegDTO leg = loadDynamicLeg(
                tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        if (leg == null) {
            return false;
        }
        LocalDateTime depRef = leg.getRealDepTimeLc() != null ? leg.getRealDepTimeLc() : leg.getPlanDepTimeLc();
        if (depRef == null || depRef.isAfter(LocalDateTime.now())) {
            return false;
        }
        return Duration.between(depRef, LocalDateTime.now()).toHours() >= hours;
    }

    /**
     * 判断航段是否仍处于自然日修改窗口内（{@code !LocalDate.now().isAfter(flightDate.plusDays(maxDays))}），
     * 受 {@code SPC_BOOKING_FLIGHT_DEP_SS} 控制。
     */
    public boolean isWithinUpdateDays(Long tenantId, String carrierCode, String flightNo,
                                      LocalDate flightDate, String depAirportCode, String arrAirportCode,
                                      long maxDays) {
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)) {
            return true;
        }
        if (flightDate != null && LocalDate.now().isAfter(flightDate.plusDays(maxDays))) {
            return false;
        }
        return !isDepartedOverHours(tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode, maxDays * 24L);
    }

    /**
     * 校验起飞后细粒度改备注限制：
     * <ul>
     *     <li>修改结算航班/结算日期：航班一起飞即禁止；</li>
     *     <li>修改板箱/限制数：起飞超 48h 禁止，48h 内必填 editSegReason；</li>
     *     <li>其他备注修改：起飞超 48h 禁止。</li>
     * </ul>
     */
    public void validatePostDepartureModification(Long tenantId, String carrierCode, String flightNo,
                                                  LocalDate flightDate, String depAirportCode, String arrAirportCode,
                                                  boolean modifiedAccFlight, boolean modifiedUldOrLimit,
                                                  String editSegReason) {
        if (configFlagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)) {
            return;
        }
        boolean departed = isFlightDeparted(tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        if (!departed) {
            return;
        }
        if (modifiedAccFlight) {
            throw new BusinessException(400, "航班已起飞，禁止修改结算航班与结算日期");
        }
        boolean over48h = isDepartedOverHours(tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode, 48);
        if (over48h) {
            throw new BusinessException(400, "航班起飞已超过 48 小时，禁止修改航段备注或板箱信息");
        }
        if (modifiedUldOrLimit && (editSegReason == null || editSegReason.isBlank())) {
            throw new BusinessException(400, "航班起飞后 48 小时内修改板箱或限制数，必须填写修改原因(editSegReason)");
        }
    }

    private InternalServiceContracts.DynamicLegDTO loadDynamicLeg(Long tenantId, String carrierCode, String flightNo,
                                                                  LocalDate flightDate, String depAirportCode,
                                                                  String arrAirportCode) {
        R<InternalServiceContracts.DynamicLegDTO> resp = flightInternalClient.getDynamicByKey(
                tenantId, tenantId, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode);
        return (resp != null && resp.getCode() == 200) ? resp.getData() : null;
    }
}
