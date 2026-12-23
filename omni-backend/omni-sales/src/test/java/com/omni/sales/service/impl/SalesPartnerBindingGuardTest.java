package com.omni.sales.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.finance.ApprovedTaxProjection;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.sales.client.CrmInternalClient;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 销售侧客商准入与法人绑定守防线单元测试。
 */
@ExtendWith(MockitoExtension.class)
class SalesPartnerBindingGuardTest {

    @Mock private SalQuoteMapper quoteMapper;
    @Mock private SalQuoteLineMapper quoteLineMapper;
    @Mock private SalOrderMapper orderMapper;
    @Mock private SalOrderLineMapper orderLineMapper;
    @Mock private CrmInternalClient crmClient;
    @Mock private MasterInternalClient masterClient;
    @Mock private ProjectOrderAccess projectAccess;
    @Mock private ApprovedTaxProjection taxes;
    @InjectMocks private SalesOrderServiceImpl service;

    /** 未绑定我方法人时返回结构化 409，供前端引导绑定。 */
    @Test
    void shouldReturnStructured409WhenPartnerNotBoundToLegalEntity() {
        MasterInternalClient.PartnerSummary partner = partner(10L, 1, "APPROVED", "ACTIVE", 0, 0);
        when(masterClient.partnerLegalEntityBinding(eq(1L), eq(1L), eq(10L),
                eq("LE-PILOT-01"), eq("CUSTOMER")))
                .thenReturn(R.ok(binding(false, "ACTIVE")));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requirePartnerAdmission",
                1L, partner, "LE-PILOT-01"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    org.assertj.core.api.Assertions.assertThat(business.getCode()).isEqualTo(409);
                    org.assertj.core.api.Assertions.assertThat(business.getMessage())
                            .contains("PARTNER_LEGAL_ENTITY_NOT_BOUND:10:LE-PILOT-01");
                });
    }

    /** 伙伴被拉黑（非内部客商）时拒绝交易。 */
    @Test
    void shouldRejectBlacklistedExternalPartner() {
        MasterInternalClient.PartnerSummary partner = partner(10L, 1, "APPROVED", "ACTIVE", 1, 0);

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requirePartnerAdmission",
                1L, partner, "LE-PILOT-01"))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(403);
    }

    /** 内部客商豁免审批/黑名单校验，但仍要求法人绑定 ACTIVE。 */
    @Test
    void shouldAllowInternalPartnerWhenBindingActive() {
        MasterInternalClient.PartnerSummary partner = partner(20L, 1, "PENDING", "INACTIVE", 1, 1);
        when(masterClient.partnerLegalEntityBinding(eq(1L), eq(1L), eq(20L),
                eq("LE-PILOT-01"), eq("CUSTOMER")))
                .thenReturn(R.ok(binding(true, "ACTIVE")));

        assertThatCode(() -> ReflectionTestUtils.invokeMethod(service, "requirePartnerAdmission",
                1L, partner, "LE-PILOT-01")).doesNotThrowAnyException();
    }

    /** 绑定已停用时返回结构化 409。 */
    @Test
    void shouldRejectSuspendedLegalEntityBinding() {
        MasterInternalClient.PartnerSummary partner = partner(10L, 1, "APPROVED", "ACTIVE", 0, 0);
        when(masterClient.partnerLegalEntityBinding(eq(1L), eq(1L), eq(10L),
                eq("LE-PILOT-01"), eq("CUSTOMER")))
                .thenReturn(R.ok(binding(true, "SUSPENDED")));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requirePartnerAdmission",
                1L, partner, "LE-PILOT-01"))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    private MasterInternalClient.PartnerSummary partner(Long id, int status, String approval,
                                                        String business, int blacklisted, int internal) {
        MasterInternalClient.PartnerSummary partner = new MasterInternalClient.PartnerSummary();
        partner.setId(id);
        partner.setPartnerCode("P-" + id);
        partner.setPartnerName("测试伙伴" + id);
        partner.setStatus(status);
        partner.setApprovalStatus(approval);
        partner.setBusinessStatus(business);
        partner.setBlacklisted(blacklisted);
        partner.setIsInternal(internal);
        partner.setRoles(List.of("CUSTOMER", "SUPPLIER"));
        return partner;
    }

    private MasterInternalClient.PartnerLegalEntityBinding binding(boolean bound, String cooperation) {
        MasterInternalClient.PartnerLegalEntityBinding binding = new MasterInternalClient.PartnerLegalEntityBinding();
        binding.setPartnerId(10L);
        binding.setBound(bound);
        binding.setCooperationStatus(cooperation);
        binding.setApprovalStatus("APPROVED");
        binding.setBusinessStatus("ACTIVE");
        binding.setBlacklisted(0);
        return binding;
    }
}
