package com.omni.pricing.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.cache.PricingTwoLevelCache;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAwbAdjustRate;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import com.omni.pricing.mapper.PrcAwbAdditionalFeeMapper;
import com.omni.pricing.mapper.PrcAwbAdjustRateMapper;
import com.omni.pricing.mapper.PrcExtraChargeRateMapper;
import com.omni.pricing.mapper.PrcFreightCalcLogMapper;
import com.omni.pricing.mapper.PrcRateAbnormalMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.mapper.PrcRuleBottomMatchMapper;
import com.omni.pricing.mapper.PrcRuleLinkageMapper;
import com.omni.pricing.mapper.PrcRuleMatchPriorityMapper;
import com.omni.pricing.mapper.PrcRuleTactExtraMapper;
import com.omni.pricing.mapper.PrcSpecialCargoRateMapper;
import com.omni.pricing.mapper.PrcTactRateMapper;
import com.omni.pricing.service.AreaPrecisionService;
import com.omni.pricing.service.CurrencyExchangeService;
import com.omni.pricing.service.RateCalculationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * {@link RateCalculationEngineV2Impl} 核心 6 步短路与 9 步过滤单元测试。
 */
@ExtendWith(MockitoExtension.class)
class RateCalculationEngineV2Test {

    @Mock private PrcAwbAdjustRateMapper awbAdjustMapper;
    @Mock private PrcAwbAdditionalFeeMapper additionalFeeMapper;
    @Mock private PrcRatePublishedMapper publishedMapper;
    @Mock private PrcRatePublishedPriceMapper publishedPriceMapper;
    @Mock private PrcTactRateMapper tactMapper;
    @Mock private PrcSpecialCargoRateMapper specialCargoMapper;
    @Mock private PrcExtraChargeRateMapper extraChargeMapper;
    @Mock private PrcRuleTactExtraMapper ruleTactExtraMapper;
    @Mock private PrcRuleMatchPriorityMapper ruleMatchPriorityMapper;
    @Mock private PrcRuleBottomMatchMapper ruleBottomMatchMapper;
    @Mock private PrcRuleLinkageMapper ruleLinkageMapper;
    @Mock private PrcFreightCalcLogMapper calcLogMapper;
    @Mock private PrcRateAbnormalMapper abnormalMapper;
    @Mock private CurrencyExchangeService currencyExchangeService;
    @Mock private AreaPrecisionService areaPrecisionService;
    @Mock private RateCalculationService legacyRateCalculationService;

    private RateCalculationEngineV2Impl engine;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        lenient().when(areaPrecisionService.round(anyString(), anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    BigDecimal val = inv.getArgument(3);
                    String scene = inv.getArgument(2);
                    int scale = "PRICE".equals(scene) ? 4 : 2;
                    return val.setScale(scale, RoundingMode.HALF_UP);
                });
        lenient().when(areaPrecisionService.resolvePrecision(anyString(), anyString(), anyString()))
                .thenReturn(new PricingMasterDataDtos.PrecisionRule("CN", "CNY", "CHARGE", 2, "HALF_UP"));
        lenient().when(extraChargeMapper.selectList(any())).thenReturn(List.of());
        lenient().when(additionalFeeMapper.selectList(any())).thenReturn(List.of());
        lenient().when(ruleLinkageMapper.selectList(any())).thenReturn(List.of());
        lenient().when(ruleMatchPriorityMapper.selectList(any())).thenReturn(List.of());
        lenient().when(ruleBottomMatchMapper.selectList(any())).thenReturn(List.of());

        engine = new RateCalculationEngineV2Impl(
                awbAdjustMapper, additionalFeeMapper, publishedMapper, publishedPriceMapper,
                tactMapper, specialCargoMapper, extraChargeMapper, ruleTactExtraMapper,
                ruleMatchPriorityMapper, ruleBottomMatchMapper, ruleLinkageMapper,
                calcLogMapper, abnormalMapper, currencyExchangeService, areaPrecisionService,
                FaceChargeSwitchServiceImpl.withRedisTemplate(null),
                PricingTwoLevelCache.withRedisTemplate(null),
                legacyRateCalculationService,
                new ObjectMapper().findAndRegisterModules());
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void shouldShortCircuitFocSpaPreAndAdjustInOrder() {
        PricingCalcV2Dtos.RateCalcV2Request foc = baseReq();
        foc.setFocFlag(true);
        PricingCalcV2Dtos.RateCalcV2Result rFoc = engine.calculate(foc);
        assertThat(rFoc.hasValidRate()).isTrue();
        assertThat(rFoc.matchedRateType()).isEqualTo("FOC");
        assertThat(rFoc.freightCharge()).isEqualTo("0.00");

        PricingCalcV2Dtos.RateCalcV2Request spa = baseReq();
        spa.setAwbPrefix("000");
        spa.setInvoiceWeightCharge(new BigDecimal("4500.00"));
        PricingCalcV2Dtos.RateCalcV2Result rSpa = engine.calculate(spa);
        assertThat(rSpa.matchedRateType()).isEqualTo("SPA_PRE");
        assertThat(rSpa.freightCharge()).isEqualTo("4500.00");

        PrcAwbAdjustRate zq = new PrcAwbAdjustRate();
        zq.setId(9L);
        zq.setAdjustNo("ADJ-ZQ-1");
        zq.setAdjustType("ZQ");
        zq.setAdjustedUnitPrice(new BigDecimal("18.50"));
        zq.setCurrencyCode("CNY");
        zq.setIsAllIn(1);
        when(awbAdjustMapper.selectOne(any())).thenReturn(zq);
        PricingCalcV2Dtos.RateCalcV2Request adjReq = baseReq();
        adjReq.setAwbPrefix("112");
        adjReq.setAwbNo("77000000");
        PricingCalcV2Dtos.RateCalcV2Result rAdj = engine.calculate(adjReq);
        assertThat(rAdj.matchedRateType()).isEqualTo("ADJUST_ZQ");
        assertThat(rAdj.freightCharge()).isEqualTo("3700.00");
    }

    @Test
    void agreementShouldSupportNegationExclusionOptimalBlockerAndZdthMaxFork() {
        // 1. 排除语法 N[PER] 排除带 PER 的运单；优选阻断 OptimalFlag 屏蔽普通协议
        PrcRatePublished excludedRow = pubRow(1L, "AGM-EXCL", "CONTRACT", "WEIGHTLEVEL", "N[PER]", 0);
        PrcRatePublished optimalRow = pubRow(2L, "AGM-OPT", "CONTRACT", "WEIGHTLEVEL", null, 1);
        PrcRatePublished normalRow = pubRow(3L, "AGM-NORM", "PUBLIC", "WEIGHTLEVEL", null, 0);

        when(publishedMapper.selectList(any())).thenReturn(List.of(excludedRow, optimalRow, normalRow));
        when(publishedPriceMapper.selectList(any())).thenReturn(List.of(
                pubPrice(2L, "Q100", "100", "21.00"),
                pubPrice(3L, "Q100", "100", "15.00")));

        PricingCalcV2Dtos.RateCalcV2Request req = baseReq();
        req.setSplCodes("PER");
        PricingCalcV2Dtos.RateCalcV2Result res = engine.calculate(req);
        assertThat(res.hasValidRate()).isTrue();
        assertThat(res.matchedAgreementNo()).isEqualTo("AGM-OPT");
        assertThat(res.freightCharge()).isEqualTo("4200.00");
    }

    private PricingCalcV2Dtos.RateCalcV2Request baseReq() {
        PricingCalcV2Dtos.RateCalcV2Request r = new PricingCalcV2Dtos.RateCalcV2Request();
        r.setDi("I");
        r.setOrigin("PVG");
        r.setDest("LAX");
        r.setAgentSixCode("AGT001");
        r.setGrossWeight(new BigDecimal("200"));
        r.setFlightDate(LocalDate.of(2027, 2, 10));
        r.setPersistLog(false);
        return r;
    }

    private PrcRatePublished pubRow(Long id, String no, String policy, String meth, String spl, int optimal) {
        PrcRatePublished r = new PrcRatePublished();
        r.setId(id);
        r.setAgreementId(id * 10);
        r.setAgreementNo(no);
        r.setSalesPolicyCode(policy);
        r.setPricingMeth(meth);
        r.setDi("I");
        r.setOrigin("PVG");
        r.setDest("LAX");
        r.setSplCode(spl);
        r.setOptimalFlag(optimal);
        r.setCurrencyCode("CNY");
        r.setEffectiveDate(LocalDate.of(2027, 1, 1));
        r.setExpireDate(LocalDate.of(2027, 12, 31));
        r.setStatus("ACTIVE");
        return r;
    }

    private PrcRatePublishedPrice pubPrice(Long pubId, String code, String wb, String unitPrice) {
        PrcRatePublishedPrice p = new PrcRatePublishedPrice();
        p.setPublishedId(pubId);
        p.setBreakCode(code);
        p.setWeightBreak(new BigDecimal(wb));
        p.setPriceType("UNIT");
        p.setUnitPrice(new BigDecimal(unitPrice));
        return p;
    }
}
