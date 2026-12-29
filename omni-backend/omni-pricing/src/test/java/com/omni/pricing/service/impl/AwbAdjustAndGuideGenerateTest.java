package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAdjustThreshold;
import com.omni.pricing.entity.PrcGuideGenConfig;
import com.omni.pricing.entity.PrcGuideRate;
import com.omni.pricing.entity.PrcTactRate;
import com.omni.pricing.job.GuideGenerateJobHandler;
import com.omni.pricing.mapper.PrcAdjustThresholdMapper;
import com.omni.pricing.mapper.PrcAwbAdditionalFeeMapper;
import com.omni.pricing.mapper.PrcAwbAdjustExtraMapper;
import com.omni.pricing.mapper.PrcAwbAdjustRateMapper;
import com.omni.pricing.mapper.PrcExtraChargeRateMapper;
import com.omni.pricing.mapper.PrcGuideGenConfigMapper;
import com.omni.pricing.mapper.PrcGuideRateMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.mapper.PrcRuleBottomMatchMapper;
import com.omni.pricing.mapper.PrcRuleLinkageMapper;
import com.omni.pricing.mapper.PrcRuleMatchPriorityMapper;
import com.omni.pricing.mapper.PrcRuleTactExtraMapper;
import com.omni.pricing.mapper.PrcSpecialCargoRateMapper;
import com.omni.pricing.mapper.PrcTactRateMapper;
import com.omni.pricing.service.PricingSerialService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 账前/账后运单调整风控与指导价分位数自动滚动生成单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AwbAdjustAndGuideGenerateTest {

    @Mock private PrcTactRateMapper tactMapper;
    @Mock private PrcSpecialCargoRateMapper specialCargoMapper;
    @Mock private PrcExtraChargeRateMapper extraChargeMapper;
    @Mock private PrcRuleTactExtraMapper ruleTactExtraMapper;
    @Mock private PrcAwbAdjustRateMapper awbAdjustMapper;
    @Mock private PrcAwbAdjustExtraMapper awbAdjustExtraMapper;
    @Mock private PrcAwbAdditionalFeeMapper additionalFeeMapper;
    @Mock private PrcAdjustThresholdMapper thresholdMapper;
    @Mock private PrcGuideRateMapper guideRateMapper;
    @Mock private PrcGuideGenConfigMapper guideGenConfigMapper;
    @Mock private PrcRuleMatchPriorityMapper ruleMatchPriorityMapper;
    @Mock private PrcRuleBottomMatchMapper ruleBottomMatchMapper;
    @Mock private PrcRuleLinkageMapper ruleLinkageMapper;
    @Mock private PrcRatePublishedMapper ratePublishedMapper;
    @Mock private PrcRatePublishedPriceMapper ratePublishedPriceMapper;
    @Mock private PricingSerialService serialService;

    private PricingSpecialTariffServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        service = new PricingSpecialTariffServiceImpl(
                tactMapper, specialCargoMapper, extraChargeMapper, ruleTactExtraMapper,
                awbAdjustMapper, awbAdjustExtraMapper, additionalFeeMapper, thresholdMapper,
                guideRateMapper, guideGenConfigMapper, ruleMatchPriorityMapper, ruleBottomMatchMapper,
                ruleLinkageMapper, ratePublishedMapper, ratePublishedPriceMapper, serialService);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void awbAdjustShouldValidateMod7DuplicateAndThreshold() {
        PricingSpecialDtos.AwbAdjustSaveRequest req = new PricingSpecialDtos.AwbAdjustSaveRequest();
        req.setAdjustType("ZQ");
        req.setAwbPrefix("112");
        req.setAwbNo("10000019"); // Mod7 错误（1000001 % 7 = 2）
        req.setOrigin("PVG");
        req.setDest("LAX");
        req.setAdjustedUnitPrice(new BigDecimal("18.00"));
        req.setReason("大客户特批");
        assertThatThrownBy(() -> service.saveAwbAdjust(null, req))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Mod7");

        req.setAwbNo("10000012"); // 合法 Mod7
        when(awbAdjustMapper.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.saveAwbAdjust(null, req))
                .isInstanceOf(BusinessException.class).hasMessageContaining("重复录入");

        when(awbAdjustMapper.selectCount(any())).thenReturn(0L);
        PrcAdjustThreshold thr = new PrcAdjustThreshold();
        thr.setMinUnitPrice(new BigDecimal("15.00"));
        when(thresholdMapper.selectOne(any())).thenReturn(thr);
        req.setAdjustedUnitPrice(new BigDecimal("11.00"));
        assertThatThrownBy(() -> service.saveAwbAdjust(null, req))
                .isInstanceOf(BusinessException.class).hasMessageContaining("红线最低单价");
    }

    @Test
    void guideGenerateJobShouldComputeQuantileAndClosePreviousGuideRates() {
        PrcGuideGenConfig cfg = new PrcGuideGenConfig();
        cfg.setConfigCode("GUIDE-CFG-PVG-LAX");
        cfg.setDi("I");
        cfg.setOrigin("PVG");
        cfg.setDest("LAX");
        cfg.setCargoType("GEN");
        cfg.setQuantilePct(new BigDecimal("0.5000"));
        cfg.setFloorRatio(new BigDecimal("0.8500"));
        cfg.setValidityDays(30);
        cfg.setCurrencyCode("CNY");
        cfg.setStatus("ACTIVE");

        PrcTactRate s1 = new PrcTactRate();
        s1.setWeightBreak(new BigDecimal("100"));
        s1.setUnitPrice(new BigDecimal("20.00"));
        PrcTactRate s2 = new PrcTactRate();
        s2.setWeightBreak(new BigDecimal("100"));
        s2.setUnitPrice(new BigDecimal("24.00"));
        PrcTactRate s3 = new PrcTactRate();
        s3.setWeightBreak(new BigDecimal("100"));
        s3.setUnitPrice(new BigDecimal("30.00"));

        PrcGuideRate oldGuide = new PrcGuideRate();
        oldGuide.setId(88L);
        oldGuide.setEffectiveDate(LocalDate.of(2026, 12, 1));
        oldGuide.setExpireDate(LocalDate.of(2027, 1, 31));
        oldGuide.setStatus("ACTIVE");

        when(guideGenConfigMapper.selectList(any())).thenReturn(List.of(cfg));
        when(ratePublishedMapper.selectList(any())).thenReturn(List.of());
        when(tactMapper.selectList(any())).thenReturn(List.of(s1, s2, s3));
        when(guideRateMapper.selectList(any())).thenReturn(List.of(oldGuide));
        when(guideRateMapper.selectOne(any())).thenReturn(null);

        GuideGenerateJobHandler handler = new GuideGenerateJobHandler(service);
        PricingSpecialDtos.GuideGenerateSummary summary = handler.runForTenant(1L, LocalDate.of(2027, 1, 1));
        assertThat(summary.generatedCount()).isEqualTo(1);
        assertThat(summary.closedPreviousCount()).isEqualTo(1);
        assertThat(oldGuide.getExpireDate()).isEqualTo(LocalDate.of(2026, 12, 31));

        ArgumentCaptor<PrcGuideRate> captor = ArgumentCaptor.forClass(PrcGuideRate.class);
        verify(guideRateMapper).insert(captor.capture());
        assertThat(captor.getValue().getGuidePrice()).isEqualByComparingTo("24.0000");
        assertThat(captor.getValue().getMinGuidePrice()).isEqualByComparingTo("20.4000");
        assertThat(captor.getValue().getSourceType()).isEqualTo("AUTO_GEN");
    }
}
