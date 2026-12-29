package com.omni.pricing.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.entity.PrcAgreementQuota;
import com.omni.pricing.entity.PrcEventInbox;
import com.omni.pricing.mapper.PrcAgreementQuotaMapper;
import com.omni.pricing.mapper.PrcEventInboxMapper;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 协议考核量核销与幂等消费单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AgreementQuotaServiceImplTest {

    @Mock
    private PrcAgreementQuotaMapper quotaMapper;
    @Mock
    private PrcEventInboxMapper inboxMapper;

    @InjectMocks
    private AgreementQuotaServiceImpl service;

    @Test
    void applyQuotaUsageShouldIncrementRollbackAndDeduplicateByInbox() {
        PrcAgreementQuota quota = new PrcAgreementQuota();
        quota.setId(1L);
        quota.setAgentSixCode("AGT001");
        quota.setSalesPolicyCode("CONTRACT");
        quota.setOrigin("PVG");
        quota.setDest("LAX");
        quota.setCheckType("03");
        quota.setAgreedWeight(new BigDecimal("50000.000"));
        quota.setCompletedWeight(new BigDecimal("1000.000"));
        quota.setDailyPlannedWeight(new BigDecimal("5000.000"));
        quota.setDailyActualWeight(new BigDecimal("200.000"));
        quota.setEffectiveDate(LocalDate.of(2026, 1, 1));
        quota.setStatus("ACTIVE");

        PricingDtos.BookingQuotaEventPayload confirm = new PricingDtos.BookingQuotaEventPayload();
        confirm.setEventId("evt-001");
        confirm.setTenantId(1L);
        confirm.setAgentSixCode("AGT001");
        confirm.setSalesPolicyCode("CONTRACT");
        confirm.setOrigin("PVG");
        confirm.setDest("LAX");
        confirm.setFlightDate(LocalDate.of(2026, 6, 1));
        confirm.setDeltaWeight(new BigDecimal("500.000"));

        when(inboxMapper.selectCount(any())).thenReturn(0L);
        when(quotaMapper.selectList(any())).thenReturn(List.of(quota));
        when(quotaMapper.selectById(1L)).thenReturn(quota);
        when(quotaMapper.updateById(any(PrcAgreementQuota.class))).thenReturn(1);

        assertThat(service.applyQuotaUsageIdempotent(confirm)).isTrue();
        assertThat(quota.getCompletedWeight()).isEqualByComparingTo("1500.000");
        assertThat(quota.getDailyActualWeight()).isEqualByComparingTo("700.000");

        // 重复事件 ID 幂等跳过
        when(inboxMapper.selectCount(any())).thenReturn(1L);
        assertThat(service.applyQuotaUsageIdempotent(confirm)).isFalse();
        verify(inboxMapper).insert(any(PrcEventInbox.class));

        // 取消回退（负数扣回，且下限为 0）
        PricingDtos.BookingQuotaEventPayload rollback = new PricingDtos.BookingQuotaEventPayload();
        rollback.setEventId("evt-002");
        rollback.setTenantId(1L);
        rollback.setAgentSixCode("AGT001");
        rollback.setSalesPolicyCode("CONTRACT");
        rollback.setOrigin("PVG");
        rollback.setDest("LAX");
        rollback.setFlightDate(LocalDate.of(2026, 6, 1));
        rollback.setDeltaWeight(new BigDecimal("-2000.000"));

        when(inboxMapper.selectCount(any())).thenReturn(0L);
        assertThat(service.applyQuotaUsageIdempotent(rollback)).isTrue();
        assertThat(quota.getCompletedWeight()).isEqualByComparingTo("0.000");
        assertThat(quota.getDailyActualWeight()).isEqualByComparingTo("0.000");
    }

    @Test
    void zeroDeltaShouldSkipWithoutWritingInbox() {
        PricingDtos.BookingQuotaEventPayload zero = new PricingDtos.BookingQuotaEventPayload();
        zero.setEventId("evt-zero");
        zero.setTenantId(1L);
        zero.setDeltaWeight(BigDecimal.ZERO);

        assertThat(service.applyQuotaUsageIdempotent(zero)).isFalse();
        verify(inboxMapper, never()).insert(any(PrcEventInbox.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageQuotasShouldNormalizeBoundsAndReturnPageResult() {
        PrcAgreementQuota quota = new PrcAgreementQuota();
        quota.setId(10L);
        quota.setAgreementNo("AGM-2026-01");
        quota.setAgentSixCode("AGT001");
        quota.setSalesPolicyCode("CONTRACT");
        quota.setStatus("ACTIVE");

        Page<PrcAgreementQuota> mockPage = new Page<>(1, 200, 1);
        mockPage.setRecords(List.of(quota));
        when(quotaMapper.selectPage(any(Page.class), any())).thenReturn(mockPage);

        PageResult<PrcAgreementQuota> result = service.pageQuotas(0, 500, "agt001", "contract", "active");
        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getCurrent()).isEqualTo(1L);
        assertThat(result.getSize()).isEqualTo(200L);
        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().getFirst().getAgreementNo()).isEqualTo("AGM-2026-01");
    }
}
