package com.omni.booking.service.impl;

import com.omni.booking.client.CrmRatingInternalClient;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.booking.service.BookingRuleService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.booking.validation.handler.BookingCrudValidationHandlers;
import com.omni.booking.validation.handler.BookingWorkbenchValidationHandlers;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-05 15 项核心校验精修、累加计费重算价、市场评级清空与 RFS fail-closed 单元测试。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class BookingWp05CoreRulesTest {

    @Mock private PricingInternalClient pricingClient;
    @Mock private FlightInternalClient flightClient;
    @Mock private CrmRatingInternalClient crmRatingClient;
    @Mock private BookingMasterConfigService masterConfigService;
    @Mock private BookingRuleService bookingRuleService;
    @Mock private BookingConfigFlagService configFlagService;
    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BkgSegmentMapper segmentMapper;

    @Test
    void awbOppositeDiProbeShouldIdentifyInternationalOnlyAwb() {
        InternalServiceContracts.AwbValidateResult invalid = new InternalServiceContracts.AwbValidateResult();
        invalid.setValid(false);
        InternalServiceContracts.AwbValidateResult validIntl = new InternalServiceContracts.AwbValidateResult();
        validIntl.setValid(true);
        when(pricingClient.validateAwb(eq(1L), any())).thenReturn(R.ok(invalid), R.ok(validIntl));

        assertThatThrownBy(() -> BookingCrudValidationHandlers.validateAwbWithOppositeDiProbe(
                pricingClient, 1L, "112", "10000012", "SHA001", "D"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("BOOKING_AWB_INTERNATIONAL_ONLY");
    }

    @Test
    void vipAndBupSphcdAndGroupedCapacityShouldEnforceRules() {
        // 1. VIP 授权
        BookingCrudValidationHandlers.ParticipantVipHandler vipHandler =
                new BookingCrudValidationHandlers.ParticipantVipHandler(masterConfigService);
        BookingCoreDtos.BookingSaveRequest req = new BookingCoreDtos.BookingSaveRequest();
        req.setOrigin("PVG");
        req.setDest("LAX");
        req.setDi("I");
        req.setOwnParticipantCode("SHA001");
        req.setVipParticipantCode("VIP999");
        when(masterConfigService.isVipAuthorized("SHA001", "VIP999", "I", "PVG")).thenReturn(false);

        BookingValidationContext ctx = BookingValidationContext.builder().tenantId(1L).saveRequest(req).build();
        assertThatThrownBy(() -> vipHandler.validate(ctx))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("VIP");

        // 2. BUP 由 sphcd 含 BUP 触发：无协议拦截 + 国际 PGA 拦截
        BookingCrudValidationHandlers.BupAuthorizationHandler bupHandler =
                new BookingCrudValidationHandlers.BupAuthorizationHandler(masterConfigService);
        req.setSphcd("GEN,BUP");
        req.setUldFlag("N"); // 即使 uldFlag=N，sphcd 含 BUP 也必须触发校验
        BookingCoreDtos.SegmentInput seg = new BookingCoreDtos.SegmentInput();
        seg.setCarrierCode("CK");
        seg.setFlightNo("221");
        seg.setFlightDate(LocalDate.of(2026, 7, 1));
        seg.setDepAirportCode("PVG");
        seg.setArrAirportCode("LAX");
        seg.setReqUld(List.of("1(PGA)"));
        req.setSegments(List.of(seg));

        assertThatThrownBy(() -> bupHandler.validate(ctx))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PGA");

        seg.setReqUld(List.of("1(PMC)"));
        when(masterConfigService.hasValidBupLicense("SHA001", "CK", "PVG", "LAX", seg.getFlightDate())).thenReturn(false);
        assertThatThrownBy(() -> bupHandler.validate(ctx))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("BUP");

        // 3. CapacitySum 按 (dep, arr) 分组 <= 主表
        BookingCrudValidationHandlers.CapacitySumHandler capHandler =
                new BookingCrudValidationHandlers.CapacitySumHandler();
        req.setPieces(10);
        req.setWeight(new BigDecimal("100.000"));
        req.setVolume(new BigDecimal("1.000"));
        seg.setReqPieces(6);
        seg.setReqWeight(new BigDecimal("60.000"));
        seg.setReqVolume(new BigDecimal("0.600"));
        assertThatCode(() -> capHandler.validate(ctx)).doesNotThrowAnyException();

        seg.setReqWeight(new BigDecimal("120.000"));
        assertThatThrownBy(() -> capHandler.validate(ctx))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不得超过");
    }

    @Test
    void remarksSphcdAnd11LimitedPoliciesShouldEnforceValidation() {
        BookingWorkbenchValidationHandlers.RemarksSphcdHandler sphHandler =
                new BookingWorkbenchValidationHandlers.RemarksSphcdHandler(bookingRuleService, masterConfigService, segmentMapper);
        BkgReservation res = new BkgReservation();
        res.setId(1L);
        res.setOrigin("PVG");
        res.setDest("FRA");
        res.setOwnParticipantCode("SHA001");
        BkgSegment seg = new BkgSegment();
        seg.setId(10L);
        seg.setCarrierCode("CK");
        seg.setFlightNo("211");
        seg.setDepAirportCode("PVG");
        seg.setArrAirportCode("FRA");
        seg.setFlightDate(LocalDate.of(2026, 7, 1));
        seg.setStatus("SS");
        seg.setSalesPolicyCode("PMJB");

        doThrow(new BusinessException(400, "命中航站禁运")).when(bookingRuleService).doMatchEmbargo(any());

        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(1L)
                .existingReservation(res)
                .existingSegments(List.of(seg))
                .targetSegment(seg)
                .targetSphcd("DGR")
                .sphcdCheck(true)
                .modifiedUldOrLimit(true)
                .build();
        assertThatThrownBy(() -> sphHandler.validate(ctx))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("禁运");

        // 11 政策码 PMJB 必填 limitFlag
        BookingWorkbenchValidationHandlers.RemarksLimitFlagHandler limitHandler =
                new BookingWorkbenchValidationHandlers.RemarksLimitFlagHandler();
        assertThatThrownBy(() -> limitHandler.validate(ctx))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PMJB");
    }

    @Test
    void rateEstimateShouldAggregateParentChildAddUpWeightAndRecalcEstPullFee() {
        RateEstimateServiceImpl rateService = new RateEstimateServiceImpl(reservationMapper, segmentMapper, pricingClient);

        BkgReservation parent = new BkgReservation();
        parent.setId(1L);
        parent.setChargeWeight(new BigDecimal("500.000"));
        parent.setWeight(new BigDecimal("500.000"));
        parent.setVolume(new BigDecimal("3.000"));

        BkgReservation child1 = new BkgReservation();
        child1.setId(2L);
        child1.setParentResId(1L);
        child1.setChargeWeight(new BigDecimal("350.000"));
        BkgReservation child2 = new BkgReservation();
        child2.setId(3L);
        child2.setParentResId(1L);
        child2.setChargeWeight(new BigDecimal("250.000"));

        when(reservationMapper.selectList(any())).thenReturn(List.of(child1, child2));
        when(segmentMapper.selectCount(any())).thenReturn(1L);

        // 父票 max(500, 350+250) = 600.000
        assertThat(rateService.calculateAddUpWeight(parent)).isEqualByComparingTo("600.000");

        // decideRate 回写单价并同步重算 SS 航段 estPullFee = estPullWeight * price
        BkgSegment ssSeg = new BkgSegment();
        ssSeg.setId(20L);
        ssSeg.setStatus("SS");
        ssSeg.setDepAirportCode("PVG");
        ssSeg.setArrAirportCode("LAX");
        ssSeg.setFlightDate(LocalDate.of(2026, 7, 1));
        ssSeg.setEstPullWeight(new BigDecimal("100.000"));

        InternalServiceContracts.RateCalcResult calc = new InternalServiceContracts.RateCalcResult();
        calc.setHasValidRate(true);
        calc.setUnitPrice("25.5000");
        calc.setTotalCharge("15300.0000");
        InternalServiceContracts.SegmentCostInfo sci = new InternalServiceContracts.SegmentCostInfo();
        sci.setSegmentId(20L);
        sci.setSegmentPrice("25.5000");
        sci.setSegmentFee("15300.0000");
        sci.setShareRate("1.0000");
        calc.setCostSegmentInfos(List.of(sci));
        when(pricingClient.calculateRate(eq(1L), any())).thenReturn(R.ok(calc));

        rateService.decideRate(1L, parent, List.of(ssSeg));
        assertThat(ssSeg.getEstPullFee()).isEqualByComparingTo("2550.0000");
    }

    @Test
    void marketRatingShouldCachePerDepAndClearOnUpdateWhenUnmatched() {
        BookingMarketRatingServiceImpl ratingService = new BookingMarketRatingServiceImpl(crmRatingClient, segmentMapper);
        BkgReservation res = new BkgReservation();
        res.setOwnParticipantCode("SHA001");
        res.setDi("I");

        BkgSegment s1 = new BkgSegment();
        s1.setId(1L);
        s1.setDepAirportCode("PVG");
        s1.setRatingResult("A");
        BkgSegment s2 = new BkgSegment();
        s2.setId(2L);
        s2.setDepAirportCode("PVG");
        s2.setRatingResult("A");

        InternalServiceContracts.CustomerRatingDTO unmatched = new InternalServiceContracts.CustomerRatingDTO();
        unmatched.setMatched(false);
        when(crmRatingClient.queryRating(1L, 1L, "SHA001", "PVG", "I")).thenReturn(R.ok(unmatched));

        ratingService.refreshCustomerRatings(1L, res, List.of(s1, s2), true);
        // 同站 PVG 仅查 1 次 CRM，且修改未命中时显式清空评级
        verify(crmRatingClient, times(1)).queryRating(1L, 1L, "SHA001", "PVG", "I");
        assertThat(s1.getRatingResult()).isNull();
        assertThat(s2.getRatingResult()).isNull();
    }

    @Test
    void secondLegPaddingShouldFailClosedWhenRfsRouteHitButNoActiveTruckAndGuardFailClosed() {
        SecondLegPaddingServiceImpl pad = new SecondLegPaddingServiceImpl(flightClient, segmentMapper);
        BkgReservation res = new BkgReservation();
        res.setId(1L);
        res.setTenantId(1L);
        res.setAwbNo("10000012");
        res.setOrigin("PEK");
        res.setTransfer1("PVG");
        res.setDest("HGH");

        BkgSegment prev = new BkgSegment();
        prev.setDepAirportCode("PEK");
        prev.setArrAirportCode("PVG");
        prev.setCarrierCode("MU");
        prev.setFlightNo("5101");
        prev.setFlightDate(LocalDate.of(2026, 7, 1));
        prev.setStd(LocalDateTime.of(2026, 7, 1, 8, 0));
        prev.setStatus("SS");

        InternalServiceContracts.RfsRouteDTO route = new InternalServiceContracts.RfsRouteDTO();
        route.setTransHours(3);
        when(flightClient.matchRfsRoute(1L, 1L, "PVG", "HGH", prev.getFlightDate())).thenReturn(R.ok(route));
        when(flightClient.getDynamicByKey(any(), any(), any(), any(), any(), any(), any())).thenReturn(R.ok(null));
        when(flightClient.listActiveRfs(eq(1L), any())).thenReturn(R.ok(List.of()));

        assertThatThrownBy(() -> pad.padIfNeeded(res, List.of(prev)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("未找到满足衔接时间的可用卡班");

        // Fail-closed 起飞守卫：无动态且 flightDate <= today 判定已起飞
        FlightDepartureGuard guard = new FlightDepartureGuard(configFlagService, flightClient);
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_FLIGHT_DEP_SS)).thenReturn(false);
        assertThat(guard.isFlightDepartedFailClosed(1L, "CK", "221", LocalDate.now(), "PVG", "LAX")).isTrue();
        assertThat(guard.isWithinUpdateDays(1L, "CK", "221", LocalDate.now().minusDays(3), "PVG", "LAX", 2)).isFalse();
    }
}
