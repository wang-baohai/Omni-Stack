package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingQuotaEnhancedDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcPenaltyRecord;
import com.omni.pricing.entity.PrcPenaltyRule;
import com.omni.pricing.entity.PrcQuotaAwbDetail;
import com.omni.pricing.entity.PrcQuotaRelief;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcPenaltyRecordMapper;
import com.omni.pricing.mapper.PrcPenaltyRuleMapper;
import com.omni.pricing.mapper.PrcQuotaAdjustMapper;
import com.omni.pricing.mapper.PrcQuotaAwbDetailMapper;
import com.omni.pricing.mapper.PrcQuotaPeriodItemMapper;
import com.omni.pricing.mapper.PrcQuotaReliefMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 考核量三调整池、空舱违约金（<=31天守卫）与 EQ 清单按 fltId 合并共显单元测试。
 */
@ExtendWith(MockitoExtension.class)
class QuotaAssessmentAndPenaltyTest {

    @Mock private PrcAgreementQuotaMapper quotaMapper;
    @Mock private PrcQuotaPeriodItemMapper periodItemMapper;
    @Mock private PrcQuotaAwbDetailMapper awbDetailMapper;
    @Mock private PrcQuotaAdjustMapper adjustMapper;
    @Mock private PrcQuotaReliefMapper reliefMapper;
    @Mock private PrcPenaltyRuleMapper penaltyRuleMapper;
    @Mock private PrcPenaltyRecordMapper penaltyRecordMapper;

    private QuotaAssessmentServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        service = new QuotaAssessmentServiceImpl(
                quotaMapper, periodItemMapper, awbDetailMapper, adjustMapper,
                reliefMapper, penaltyRuleMapper, penaltyRecordMapper);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void nonSsSegmentShouldBeIgnoredAndEqMergeShouldCoShowPoliciesExcludingIataPivot() {
        PricingQuotaEnhancedDtos.QuotaAwbUsageInput nnInput = new PricingQuotaEnhancedDtos.QuotaAwbUsageInput();
        nnInput.setQuotaId(1L);
        nnInput.setFltId("FLT-100");
        nnInput.setFlightNo("MU587");
        nnInput.setFlightDate(LocalDate.of(2027, 1, 10));
        nnInput.setPolicyType("BLBK");
        nnInput.setAwbPrefix("112");
        nnInput.setAwbNo("77000000");
        nnInput.setActualWeight(new BigDecimal("1000"));
        nnInput.setSegmentStatus("NN");
        assertThat(service.recordAwbUsage(nnInput)).isNull();

        PrcQuotaAwbDetail bk = awb("FLT-100", "BLBK", "112", "77000000", 2, "5600", "200", "5800", 0);
        PrcQuotaAwbDetail kk = awb("FLT-100", "BLKK", "112", "77000011", 1, "2800", "50", "2850", 0);
        PrcQuotaAwbDetail iata = awb("FLT-100", "BLKK", "112", "77000022", 1, "2800", "0", "2800", 1);
        when(awbDetailMapper.selectList(any())).thenReturn(List.of(bk, kk, iata));

        // 筛选 BLBK 时，同航班 FLT-100 的 BLKK 共显，且 IATA 运单被剔除出 Pivot（5600 + 2800 = 8400，而非 11200）
        List<PricingQuotaEnhancedDtos.EqMergedRowVO> rows = service.queryEqMergedRows(null, null, "BLBK");
        assertThat(rows).hasSize(1);
        PricingQuotaEnhancedDtos.EqMergedRowVO row = rows.getFirst();
        assertThat(row.policyTypes()).containsExactly("BLBK", "BLKK");
        assertThat(row.awbCount()).isEqualTo(3);
        assertThat(row.totalBlnUld()).isEqualTo(4);
        assertThat(row.mergedBlnPivotWeight()).isEqualTo("8400.000");
        assertThat(row.mergedBlnWeightDiff()).isEqualTo("250.000");
    }

    @Test
    void reliefApproveAndPenaltyGenerationShouldEnforce31DayWindow() {
        PrcAgreementQuota quota = new PrcAgreementQuota();
        quota.setId(10L);
        quota.setAgreementNo("AGM-Q-10");
        quota.setAgentSixCode("AGT001");
        quota.setSalesPolicyCode("CONTRACT");
        quota.setAgreedWeight(new BigDecimal("10000.000"));
        quota.setCompletedWeight(new BigDecimal("5000.000"));
        quota.setExpireDate(LocalDate.of(2027, 1, 31));
        quota.setStatus("ACTIVE");

        PrcQuotaRelief red = new PrcQuotaRelief();
        red.setId(1L);
        red.setQuotaId(10L);
        red.setReliefType("REDUCTION");
        red.setReliefWeight(new BigDecimal("2000.000"));
        red.setStatus("DRAFT");
        when(reliefMapper.selectById(1L)).thenReturn(red);
        when(quotaMapper.selectById(10L)).thenReturn(quota);

        PricingQuotaEnhancedDtos.ReliefBatchActionRequest act = new PricingQuotaEnhancedDtos.ReliefBatchActionRequest();
        act.setIds(List.of(1L));
        act.setAction("APPROVE");
        service.batchActionReliefs(act);
        assertThat(quota.getAgreedWeight()).isEqualByComparingTo("8000.000");

        // 超过 31 天拒绝
        PricingQuotaEnhancedDtos.PenaltyGenerateRequest badReq = new PricingQuotaEnhancedDtos.PenaltyGenerateRequest();
        badReq.setStartDate(LocalDate.of(2027, 1, 1));
        badReq.setEndDate(LocalDate.of(2027, 2, 15));
        assertThatThrownBy(() -> service.generatePenaltyBills(badReq))
                .isInstanceOf(BusinessException.class).hasMessageContaining("31");

        // 8000 * 0.9 = 7200, 已完成 5000 -> 缺口 2200 * 8.5 = 18700.00
        PrcPenaltyRule rule = new PrcPenaltyRule();
        rule.setId(5L);
        rule.setSalesPolicyCode("CONTRACT");
        rule.setCalcMode("FIXED_UNIT");
        rule.setFixedUnitPrice(new BigDecimal("8.5000"));
        rule.setGraceThresholdPct(new BigDecimal("0.9000"));
        rule.setCurrencyCode("CNY");
        when(penaltyRuleMapper.selectList(any())).thenReturn(List.of(rule));
        when(quotaMapper.selectList(any())).thenReturn(List.of(quota));

        PricingQuotaEnhancedDtos.PenaltyGenerateRequest okReq = new PricingQuotaEnhancedDtos.PenaltyGenerateRequest();
        okReq.setStartDate(LocalDate.of(2027, 1, 1));
        okReq.setEndDate(LocalDate.of(2027, 1, 31));
        List<PrcPenaltyRecord> bills = service.generatePenaltyBills(okReq);
        assertThat(bills).hasSize(1);
        assertThat(bills.getFirst().getShortfallWeight()).isEqualByComparingTo("2200.000");
        assertThat(bills.getFirst().getPenaltyAmount()).isEqualByComparingTo("18700.00");
    }

    private PrcQuotaAwbDetail awb(String fltId, String policy, String pfx, String no,
                                  int uld, String pivot, String diff, String actual, int iata) {
        PrcQuotaAwbDetail d = new PrcQuotaAwbDetail();
        d.setFltId(fltId);
        d.setFlightNo("MU587");
        d.setFlightDate(LocalDate.of(2027, 1, 10));
        d.setPolicyType(policy);
        d.setAwbPrefix(pfx);
        d.setAwbNo(no);
        d.setBlnUld(uld);
        d.setBlnPivotWeight(new BigDecimal(pivot));
        d.setBlnWeightDiff(new BigDecimal(diff));
        d.setActualWeight(new BigDecimal(actual));
        d.setIsIata(iata);
        d.setSegmentStatus("SS");
        d.setStatus("ACTIVE");
        return d;
    }
}
