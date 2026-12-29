package com.omni.booking.service.impl;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.entity.BkgApproveRule;
import com.omni.booking.entity.BkgAutoConfirmRule;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.service.BookingRuleService;
import com.omni.common.core.result.R;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 自动批复引擎单元测试（上海始发国际缺板箱拦截、豁免放行、AGREEMENT 周期/日内 checkType=03 与 AIRPORT 规则）。
 */
@ExtendWith(MockitoExtension.class)
class BookingAutoConfirmServiceImplTest {

    @Mock
    private BookingRuleService ruleService;
    @Mock
    private PricingInternalClient pricingClient;

    @InjectMocks
    private BookingAutoConfirmServiceImpl service;

    @Test
    void shanghaiInternationalMissingReqUldShouldBlockUnlessExempt() {
        BkgReservation res = reservation("PVG", "LAX", "I", "CONTRACT", null);
        BkgSegment segNoUld = segment("PVG", "LAX", "CK", "221", "CONTRACT", null);
        assertThat(service.tryAutoConfirm(res, segNoUld)).isFalse();
        assertThat(segNoUld.getStatus()).isEqualTo("NN");

        // 豁免政策 PM 即使未填 reqUld 也可进入规则评估
        BkgReservation pmRes = reservation("PVG", "LAX", "I", "PM", null);
        BkgSegment pmSeg = segment("PVG", "LAX", "CK", "221", "PM", null);
        BkgApproveRule airportRule = approveRule(2L, "AIRPORT", "NOT", "DGR", "N", "N");
        BkgAutoConfirmRule detail = new BkgAutoConfirmRule();
        detail.setRemark("豁免政策自动确认");
        when(ruleService.findMatchingApproveRules(any(), any(), any(), eq("PM"), eq("I"), any()))
                .thenReturn(List.of(airportRule));
        when(ruleService.findMatchingAutoConfirmRules(eq("PVG"), eq("LAX"), any()))
                .thenReturn(List.of(detail));

        assertThat(service.tryAutoConfirm(pmRes, pmSeg)).isTrue();
        assertThat(pmSeg.getStatus()).isEqualTo("SS");
        assertThat(pmSeg.getAutoConfirm()).isEqualTo("Y");
        assertThat(pmSeg.getSegRemarks()).isEqualTo("豁免政策自动确认");
    }

    @Test
    void agreementRuleShouldCheckPeriodAndDailyCheckType03Conservatively() {
        BkgReservation res = reservation("PVG", "LAX", "I", "CONTRACT", null);
        BkgSegment seg = segment("PVG", "LAX", "CK", "221", "CONTRACT", "[\"1(PMC)\"]");

        BkgApproveRule rule = approveRule(1L, "AGREEMENT", "NOT", "DGR", "Y", "Y");
        rule.setPeriodLimitWeightRate(15);
        rule.setDayLimitWeightRate(10);
        when(ruleService.findMatchingApproveRules(any(), any(), any(), eq("CONTRACT"), eq("I"), any()))
                .thenReturn(List.of(rule));

        // checkType != 03 时日限额保守拒绝
        InternalServiceContracts.AgreementQuotaDTO quota01 = new InternalServiceContracts.AgreementQuotaDTO();
        quota01.setCheckType("01");
        quota01.setAgreedWeight("50000.000");
        quota01.setRemainingPeriodWeight("40000.000");
        when(pricingClient.checkAgreementQuotas(eq(1L), any())).thenReturn(R.ok(List.of(quota01)));
        assertThat(service.tryAutoConfirm(res, seg)).isFalse();

        // checkType == 03 且日/周期均满足时自动批复 SS
        InternalServiceContracts.AgreementQuotaDTO quota03 = new InternalServiceContracts.AgreementQuotaDTO();
        quota03.setCheckType("03");
        quota03.setAgreedWeight("50000.000");
        quota03.setRemainingPeriodWeight("40000.000");
        quota03.setDailyPlannedWeight("5000.000");
        quota03.setRemainingDailyWeight("1000.000");
        when(pricingClient.checkAgreementQuotas(eq(1L), any())).thenReturn(R.ok(List.of(quota03)));

        assertThat(service.tryAutoConfirm(res, seg)).isTrue();
        assertThat(seg.getStatus()).isEqualTo("SS");
        assertThat(seg.getBlnUldJson()).isEqualTo("[\"1(PMC)\"]");
        assertThat(seg.getAccFlightNo()).isEqualTo("CK221");
        assertThat(seg.getRuleConfirmedId()).isEqualTo(1L);
    }

    private BkgReservation reservation(String ori, String dst, String di, String policy, String sphcd) {
        BkgReservation r = new BkgReservation();
        r.setTenantId(1L);
        r.setReservationNo("RES-TEST");
        r.setOrigin(ori);
        r.setDest(dst);
        r.setDi(di);
        r.setOwnParticipantCode("AGT001");
        r.setSalesPolicyCode(policy);
        r.setSphcd(sphcd);
        return r;
    }

    private BkgSegment segment(String dep, String arr, String carrier, String fltNo, String policy, String reqUldJson) {
        BkgSegment s = new BkgSegment();
        s.setDepAirportCode(dep);
        s.setArrAirportCode(arr);
        s.setCarrierCode(carrier);
        s.setFlightNo(fltNo);
        s.setFlightDate(LocalDate.of(2026, 7, 1));
        s.setStatus("NN");
        s.setReqPieces(5);
        s.setReqWeight(new BigDecimal("500.000"));
        s.setReqChargeWeight(new BigDecimal("500.000"));
        s.setReqVolume(new BigDecimal("2.000"));
        s.setSalesPolicyCode(policy);
        s.setReqUldJson(reqUldJson);
        return s;
    }

    private BkgApproveRule approveRule(Long id, String type, String sphRule, String sph, String dayLimit, String periodLimit) {
        BkgApproveRule r = new BkgApproveRule();
        r.setId(id);
        r.setRuleType(type);
        r.setSphRule(sphRule);
        r.setSph(sph);
        r.setDayLimit(dayLimit);
        r.setPeriodLimit(periodLimit);
        return r;
    }
}
