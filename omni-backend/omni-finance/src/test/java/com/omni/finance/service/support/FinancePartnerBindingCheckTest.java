package com.omni.finance.service.support;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.MasterPartnerInternalClient;
import feign.FeignException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 财务侧客商准入与税务/银行快照单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FinancePartnerBindingCheckTest {

    @Mock private MasterPartnerInternalClient masterPartnerInternalClient;
    @InjectMocks private PartnerMasterGuard guard;

    /** 客商被拉黑时禁止开票。 */
    @Test
    void shouldBlockInvoicingForBlacklistedCustomer() {
        MasterPartnerInternalClient.Binding binding = binding(1, "ACTIVE");
        when(masterPartnerInternalClient.partnerLegalEntityBinding(
                eq(1L), eq(1L), eq(10L), eq("LE-PILOT-01"), eq("CUSTOMER")))
                .thenReturn(R.ok(binding));

        assertThatThrownBy(() -> guard.requireInvoiceAllowed(1L, 10L, "LE-PILOT-01", true))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    /** 供应商绑定停用时禁止发起付款。 */
    @Test
    void shouldBlockSupplierPaymentWhenCooperationSuspended() {
        MasterPartnerInternalClient.Binding binding = binding(0, "SUSPENDED");
        when(masterPartnerInternalClient.partnerLegalEntityBinding(
                eq(1L), eq(1L), eq(20L), eq("LE-PILOT-01"), eq("SUPPLIER")))
                .thenReturn(R.ok(binding));

        assertThatThrownBy(() -> guard.requireSupplierPaymentAllowed(1L, 20L, "LE-PILOT-01"))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    /** 绑定 ACTIVE 时开票与付款均放行，并读取默认税务/银行快照。 */
    @Test
    void shouldAllowWhenBindingActiveAndExposeSnapshots() {
        MasterPartnerInternalClient.Binding binding = binding(0, "ACTIVE");
        MasterPartnerInternalClient.TaxProfile tax = new MasterPartnerInternalClient.TaxProfile();
        tax.setTaxNo("91330100MA2H0ABC9X");
        tax.setInvoiceTitle("杭州北辰供应链有限公司");
        binding.setDefaultTaxProfile(tax);
        MasterPartnerInternalClient.BankAccount bank = new MasterPartnerInternalClient.BankAccount();
        bank.setBankName("中国工商银行");
        bank.setAccountNo("6222020200001234");
        binding.setDefaultBankAccount(bank);
        when(masterPartnerInternalClient.partnerLegalEntityBinding(
                eq(1L), eq(1L), eq(10L), eq("LE-PILOT-01"), eq("CUSTOMER")))
                .thenReturn(R.ok(binding));
        when(masterPartnerInternalClient.partnerLegalEntityBinding(
                eq(1L), eq(1L), eq(20L), eq("LE-PILOT-01"), eq("SUPPLIER")))
                .thenReturn(R.ok(binding));

        assertThatCode(() -> guard.requireInvoiceAllowed(1L, 10L, "LE-PILOT-01", true))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard.requireSupplierPaymentAllowed(1L, 20L, "LE-PILOT-01"))
                .doesNotThrowAnyException();
    }

    /** Master 暂时不可用时降级放行，不阻断存量财务流程。 */
    @Test
    void shouldDegradeWhenMasterUnavailable() {
        FeignException exception = mock(FeignException.class);
        when(masterPartnerInternalClient.partnerLegalEntityBinding(
                eq(1L), eq(1L), eq(10L), eq("LE-PILOT-01"), eq("CUSTOMER")))
                .thenThrow(exception);

        assertThatCode(() -> guard.requireInvoiceAllowed(1L, 10L, "LE-PILOT-01", false))
                .doesNotThrowAnyException();
    }

    private MasterPartnerInternalClient.Binding binding(int blacklisted, String cooperation) {
        MasterPartnerInternalClient.Binding binding = new MasterPartnerInternalClient.Binding();
        binding.setPartnerId(10L);
        binding.setBound(true);
        binding.setBlacklisted(blacklisted);
        binding.setCooperationStatus(cooperation);
        binding.setApprovalStatus("APPROVED");
        binding.setBusinessStatus("ACTIVE");
        return binding;
    }
}
