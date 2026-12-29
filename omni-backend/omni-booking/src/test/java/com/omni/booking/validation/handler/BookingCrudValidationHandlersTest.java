package com.omni.booking.validation.handler;

import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.BookingRuleService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * WP-05 订舱创建/修改/删除全部原子校验 Handler 单元测试。
 */
@ExtendWith(MockitoExtension.class)
class BookingCrudValidationHandlersTest {

    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BookingConfigFlagService flagService;
    @Mock private PricingInternalClient pricingClient;
    @Mock private FlightInternalClient flightClient;
    @Mock private BookingRuleService ruleService;
    @Mock private BkgFlightQuotaMapper quotaMapper;
    @Mock private BkgFlightSpSaleMapper spSaleMapper;

    @Test
    void createAndCommonHandlersShouldEnforceAllBusinessConstraints() {
        BookingCoreDtos.BookingSaveRequest req = sampleRequest();
        BookingValidationContext ctx = BookingValidationContext.builder().tenantId(1L).saveRequest(req).build();

        // 1. CreateExistBookingHandler
        when(reservationMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.CreateExistBookingHandler(reservationMapper).validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已存在");

        // 2. AwbTicketValidationHandler（开关关闭查接口，开启跳过）
        when(flagService.isEnabled(BookingSpaceDtos.FLAG_TICKET_SKIP)).thenReturn(true);
        assertThatCode(() -> new BookingCrudValidationHandlers.AwbTicketValidationHandler(flagService, pricingClient).validate(ctx))
                .doesNotThrowAnyException();

        // 3. BupAuthorizationHandler（国际 BUP 禁 PGA）
        req.setUldFlag("Y");
        req.getSegments().getFirst().setReqUld(List.of("1(PGA)"));
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.BupAuthorizationHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("PGA");
        req.getSegments().getFirst().setReqUld(List.of("1(PMC)"));

        // 4. InternationalCargoDescHandler（国际品名必须英文 ASCII）
        req.setCargoDesc("中文货物描述");
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.InternationalCargoDescHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ASCII");
        req.setCargoDesc("ELECTRONIC PARTS");

        // 5. CapacitySumHandler（按 dep-arr 分组汇总 <= 主表；主表件数小于航段汇总必须拦截）
        req.setPieces(5);
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.CapacitySumHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("汇总");
        req.setPieces(10);

        // 6. InternationalTransitDimsHandler
        req.setTransfer1("PVG");
        req.setDimsDesc(null);
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.InternationalTransitDimsHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("尺寸");
        req.setDimsDesc("100x80x60");

        // 7. TruckOnlyRejectHandler
        req.getSegments().getFirst().setActype("RFS");
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.TruckOnlyRejectHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("卡班");
        req.getSegments().getFirst().setActype("B77F");

        // 8. FlightSegmentAndEmbargoHandler（航班取消拦截）
        InternalServiceContracts.DynamicLegDTO cancelled = new InternalServiceContracts.DynamicLegDTO();
        cancelled.setFlightStatus("CANCEL");
        when(flightClient.getDynamicByKey(eq(1L), eq(1L), any(), any(), any(), any(), any()))
                .thenReturn(R.ok(cancelled));
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.FlightSegmentAndEmbargoHandler(
                flightClient, pricingClient, ruleService).validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已取消");

        // 9. SalesPolicyAvailabilityHandler（销售政策未开放拦截）
        BkgFlightQuota quota = new BkgFlightQuota();
        quota.setId(5L);
        when(quotaMapper.selectOne(any())).thenReturn(quota);
        when(spSaleMapper.selectCount(any())).thenReturn(0L);
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.SalesPolicyAvailabilityHandler(quotaMapper, spSaleMapper).validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("未开放销售政策");
    }

    @Test
    void updatePreLocksAndDeleteHandlersShouldBlockIllegalChanges() {
        BkgReservation db = new BkgReservation();
        db.setId(1L);
        db.setAwbPrefix("112");
        db.setAwbNo("10000012");

        BkgSegment ssSeg = new BkgSegment();
        ssSeg.setId(10L);
        ssSeg.setStatus("SS");
        ssSeg.setSalesPolicyCode("CONTRACT");

        BookingCoreDtos.BookingSaveRequest req = sampleRequest();
        req.setAwbNo("10000023");
        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(1L).saveRequest(req).existingReservation(db).existingSegments(List.of(ssSeg)).build();

        // 修改运单号拦截
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.UpdateAwbConsistencyHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("运单号");

        // 遗漏原航段拦截
        req.setAwbNo("10000012");
        req.getSegments().getFirst().setId(null);
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.UpdateSegmentContainmentHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("遗漏");

        // SS 航段标 DEL 拦截
        req.getSegments().getFirst().setId(10L);
        req.getSegments().getFirst().setActionFlag("DEL");
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.UpdateConfirmedSegmentLockHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已确认");

        // 删除存在 SS 航段拦截
        assertThatThrownBy(() -> new BookingCrudValidationHandlers.DeleteConfirmedSegmentHandler().validate(ctx))
                .isInstanceOf(BusinessException.class).hasMessageContaining("退舱");
    }

    private BookingCoreDtos.BookingSaveRequest sampleRequest() {
        BookingCoreDtos.SegmentInput seg = new BookingCoreDtos.SegmentInput();
        seg.setDepAirportCode("PVG");
        seg.setArrAirportCode("LAX");
        seg.setCarrierCode("CK");
        seg.setFlightNo("221");
        seg.setFlightDate(LocalDate.of(2026, 7, 1));
        seg.setStd(LocalDateTime.of(2026, 7, 1, 1, 30));
        seg.setReqPieces(10);
        seg.setReqWeight(new BigDecimal("500.000"));
        seg.setReqChargeWeight(new BigDecimal("500.000"));
        seg.setReqVolume(new BigDecimal("2.000"));
        seg.setSalesPolicyCode("CONTRACT");

        BookingCoreDtos.BookingSaveRequest req = new BookingCoreDtos.BookingSaveRequest();
        req.setAwbPrefix("112");
        req.setAwbNo("10000012");
        req.setOwnParticipantCode("AGT001");
        req.setOrigin("PVG");
        req.setDest("LAX");
        req.setDi("I");
        req.setPieces(10);
        req.setWeight(new BigDecimal("500.000"));
        req.setChargeWeight(new BigDecimal("500.000"));
        req.setVolume(new BigDecimal("2.000"));
        req.setCargoDesc("GENERAL CARGO");
        req.setSalesPolicyCode("CONTRACT");
        req.setSegments(List.of(seg));
        return req;
    }
}
