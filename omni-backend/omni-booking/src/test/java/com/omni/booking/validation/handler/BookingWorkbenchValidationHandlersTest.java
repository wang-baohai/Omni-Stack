package com.omni.booking.validation.handler;

import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.common.core.result.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * WP-06 批复/改备注/转订原子校验器单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingWorkbenchValidationHandlersTest {

    @Mock
    private RfsAttachmentService rfsAttachmentService;

    @Test
    void shanghaiInternationalBlnUldShouldAcceptZeroAkeAndExemptPolicies() {
        var handler = new BookingWorkbenchValidationHandlers.ApproveShanghaiBlnUldHandler();

        BkgReservation res = new BkgReservation();
        res.setDi("I");
        res.setSalesPolicyCode("STD_112");
        BkgSegment seg = new BkgSegment();
        seg.setDepAirportCode("PVG");
        seg.setSalesPolicyCode("STD_112");

        // 缺少 blnUld 拦截
        BookingValidationContext missing = BookingValidationContext.builder()
                .existingReservation(res).targetSegment(seg).targetStatus("SS").build();
        assertThatThrownBy(() -> handler.validate(missing))
                .isInstanceOf(BusinessException.class).hasMessageContaining("blnUld");

        // 填入 0(AKE) 视为已填，放行
        BookingValidationContext zeroAke = BookingValidationContext.builder()
                .existingReservation(res).targetSegment(seg).targetStatus("SS")
                .targetBlnUld(List.of("0(AKE)")).build();
        assertThatCode(() -> handler.validate(zeroAke)).doesNotThrowAnyException();

        // 豁免政策 PM 允许空 blnUld
        seg.setSalesPolicyCode("PM");
        BookingValidationContext exempt = BookingValidationContext.builder()
                .existingReservation(res).targetSegment(seg).targetStatus("SS").build();
        assertThatCode(() -> handler.validate(exempt)).doesNotThrowAnyException();
    }

    @Test
    void rfsApproveAndFlightChangeRouteHandlersShouldEnforceHardConstraints() {
        BkgSegment rfs = new BkgSegment();
        rfs.setResId(10L);
        rfs.setActype("RFS");
        rfs.setDepAirportCode("PVG");
        rfs.setArrAirportCode("HGH");
        rfs.setCarrierCode("CK");
        rfs.setFlightNo("9001");
        rfs.setFlightDate(LocalDate.of(2026, 7, 1));

        when(rfsAttachmentService.hasValidRfsAttachment(10L)).thenReturn(false);
        BookingValidationContext rfsCtx = BookingValidationContext.builder()
                .targetSegment(rfs).targetStatus("SS").build();
        assertThatThrownBy(() -> new BookingWorkbenchValidationHandlers.ApproveRfsAttachmentHandler(rfsAttachmentService)
                .validate(rfsCtx)).isInstanceOf(BusinessException.class).hasMessageContaining("RFS");

        // 同航班转订拒绝
        BookingValidationContext sameFlight = BookingValidationContext.builder()
                .targetSegment(rfs)
                .targetCarrierCode("CK").targetFlightNo("9001").targetFlightDate(LocalDate.of(2026, 7, 1))
                .targetDepAirportCode("PVG").targetArrAirportCode("HGH").build();
        assertThatThrownBy(() -> new BookingWorkbenchValidationHandlers.FlightChangeRouteAndDiffHandler()
                .validate(sameFlight)).isInstanceOf(BusinessException.class).hasMessageContaining("相同");

        // 起降站不一致拒绝
        BookingValidationContext diffRoute = BookingValidationContext.builder()
                .targetSegment(rfs)
                .targetCarrierCode("CK").targetFlightNo("9002").targetFlightDate(LocalDate.of(2026, 7, 2))
                .targetDepAirportCode("PVG").targetArrAirportCode("NKG").build();
        assertThatThrownBy(() -> new BookingWorkbenchValidationHandlers.FlightChangeRouteAndDiffHandler()
                .validate(diffRoute)).isInstanceOf(BusinessException.class).hasMessageContaining("起降站");
    }
}
