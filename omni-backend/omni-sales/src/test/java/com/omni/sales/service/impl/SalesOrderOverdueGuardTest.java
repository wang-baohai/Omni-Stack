package com.omni.sales.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.finance.ApprovedTaxProjection;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.sales.client.CrmInternalClient;
import com.omni.sales.client.FinanceInternalClient;
import com.omni.sales.client.MasterInternalClient;
import com.omni.sales.mapper.SalOrderLineMapper;
import com.omni.sales.mapper.SalOrderMapper;
import com.omni.sales.mapper.SalQuoteLineMapper;
import com.omni.sales.mapper.SalQuoteMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 销售下单逾期硬拦截单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SalesOrderOverdueGuardTest {

    @Mock private SalQuoteMapper quoteMapper;
    @Mock private SalQuoteLineMapper quoteLineMapper;
    @Mock private SalOrderMapper orderMapper;
    @Mock private SalOrderLineMapper orderLineMapper;
    @Mock private CrmInternalClient crmClient;
    @Mock private MasterInternalClient masterClient;
    @Mock private FinanceInternalClient financeInternalClient;
    @Mock private ProjectOrderAccess projectAccess;
    @Mock private ApprovedTaxProjection taxes;
    @InjectMocks private SalesOrderServiceImpl service;

    /** 有超宽限期逾期账单的协议客户确认下单必须返回 409 PARTNER_AR_OVERDUE。 */
    @Test
    void shouldBlockConfirmWhenPartnerHasOverdueReceivables() {
        MasterInternalClient.PartnerSummary partner = partner(0);
        when(masterClient.partner(eq(1L), eq(1L), eq(10L))).thenReturn(R.ok(partner));
        FinanceInternalClient.OverdueSummary summary = new FinanceInternalClient.OverdueSummary();
        summary.setBlockTriggered(true);
        summary.setOverdueCount(2);
        summary.setOverdueAmount("1500.00");
        summary.setMaxOverdueDays(45);
        when(financeInternalClient.overdueSummary(eq(1L), eq(1L), eq("LE-PILOT-01"), eq(10L)))
                .thenReturn(R.ok(summary));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requireOverdueGuard",
                1L, 10L, "LE-PILOT-01", binding("CREDIT")))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    org.assertj.core.api.Assertions.assertThat(business.getCode()).isEqualTo(409);
                    org.assertj.core.api.Assertions.assertThat(business.getMessage())
                            .contains("PARTNER_AR_OVERDUE:10")
                            .contains("1500.00");
                });
    }

    /** PREPAID 买单模式客户跳过逾期校验。 */
    @Test
    void shouldSkipOverdueGuardForPrepaidCustomer() {
        assertThatCode(() -> ReflectionTestUtils.invokeMethod(service, "requireOverdueGuard",
                1L, 10L, "LE-PILOT-01", binding("PREPAID"))).doesNotThrowAnyException();

        verify(financeInternalClient, never()).overdueSummary(any(), any(), any(), any());
        verify(masterClient, never()).partner(any(), any(), any());
    }

    /** 内部客商豁免逾期拦截。 */
    @Test
    void shouldSkipOverdueGuardForInternalPartner() {
        when(masterClient.partner(eq(1L), eq(1L), eq(20L))).thenReturn(R.ok(partner(1)));

        assertThatCode(() -> ReflectionTestUtils.invokeMethod(service, "requireOverdueGuard",
                1L, 20L, "LE-PILOT-01", binding("CREDIT"))).doesNotThrowAnyException();

        verify(financeInternalClient, never()).overdueSummary(any(), any(), any(), any());
    }

    /** 未触发拦截时正常放行。 */
    @Test
    void shouldAllowWhenNoOverdueBlock() {
        when(masterClient.partner(eq(1L), eq(1L), eq(10L))).thenReturn(R.ok(partner(0)));
        FinanceInternalClient.OverdueSummary summary = new FinanceInternalClient.OverdueSummary();
        summary.setBlockTriggered(false);
        summary.setOverdueCount(0);
        when(financeInternalClient.overdueSummary(eq(1L), eq(1L), eq("LE-PILOT-01"), eq(10L)))
                .thenReturn(R.ok(summary));

        assertThatCode(() -> ReflectionTestUtils.invokeMethod(service, "requireOverdueGuard",
                1L, 10L, "LE-PILOT-01", binding("CREDIT"))).doesNotThrowAnyException();
    }

    private MasterInternalClient.PartnerLegalEntityBinding binding(String settlementMode) {
        MasterInternalClient.PartnerLegalEntityBinding binding = new MasterInternalClient.PartnerLegalEntityBinding();
        binding.setPartnerId(10L);
        binding.setBound(true);
        binding.setCooperationStatus("ACTIVE");
        binding.setSettlementMode(settlementMode);
        return binding;
    }

    private MasterInternalClient.PartnerSummary partner(int internal) {
        MasterInternalClient.PartnerSummary partner = new MasterInternalClient.PartnerSummary();
        partner.setId(internal == 1 ? 20L : 10L);
        partner.setPartnerCode("P");
        partner.setPartnerName("测试伙伴");
        partner.setStatus(1);
        partner.setApprovalStatus("APPROVED");
        partner.setBusinessStatus("ACTIVE");
        partner.setBlacklisted(0);
        partner.setIsInternal(internal);
        partner.setRoles(List.of("CUSTOMER"));
        return partner;
    }
}
