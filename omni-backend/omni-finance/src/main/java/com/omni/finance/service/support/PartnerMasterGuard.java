package com.omni.finance.service.support;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.MasterPartnerInternalClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 财务侧客商主数据准入守防线与税务/银行快照读取。
 * <p>Master 不可用时按降级语义跳过，保证轻量预设与主数据维护窗口期不阻断存量财务流程。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PartnerMasterGuard {

    private final MasterPartnerInternalClient masterPartnerInternalClient;

    /**
     * 开票前校验客商黑名单与合作状态，并读取开票税务档案快照供外部税务回执比对。
     *
     * @param tenantId        租户 ID
     * @param partnerId       伙伴 ID
     * @param legalEntityCode 我方法人编码
     * @param hasTaxReceipt   是否外部税务回执开票
     */
    public void requireInvoiceAllowed(Long tenantId, Long partnerId, String legalEntityCode, boolean hasTaxReceipt) {
        MasterPartnerInternalClient.Binding binding = loadBinding(tenantId, partnerId, legalEntityCode, "CUSTOMER");
        if (binding == null) {
            return;
        }
        if (Integer.valueOf(1).equals(binding.getBlacklisted()) && !Integer.valueOf(1).equals(binding.getIsInternal())) {
            throw new BusinessException(409, "客商已列入黑名单，不能开票");
        }
        if (binding.getPartnerStatus() != null && binding.getPartnerStatus() != 1) {
            throw new BusinessException(409, "客商已停用，不能开票");
        }
        if (!binding.isBound()) {
            return;
        }
        if (!"ACTIVE".equals(binding.getCooperationStatus())) {
            throw new BusinessException(409, "客商在该法人下的合作已停用，不能开票");
        }
        if (hasTaxReceipt) {
            MasterPartnerInternalClient.TaxProfile profile = binding.getDefaultTaxProfile();
            if (profile != null) {
                log.info("外部税务回执开票前读取客商开票档案快照: tenantId={}, partnerId={}, taxNo={}, invoiceTitle={}",
                        tenantId, partnerId, maskTaxNo(profile.getTaxNo()), profile.getInvoiceTitle());
            } else {
                log.info("外部税务回执开票未配置默认客商开票档案: tenantId={}, partnerId={}", tenantId, partnerId);
            }
        }
    }

    /**
     * 供应商付款申请前复核供应商非黑名单/未停用，并读取默认收款银行快照。
     *
     * @param tenantId        租户 ID
     * @param partnerId       伙伴 ID
     * @param legalEntityCode 我方法人编码
     */
    public void requireSupplierPaymentAllowed(Long tenantId, Long partnerId, String legalEntityCode) {
        MasterPartnerInternalClient.Binding binding = loadBinding(tenantId, partnerId, legalEntityCode, "SUPPLIER");
        if (binding == null) {
            return;
        }
        if (Integer.valueOf(1).equals(binding.getBlacklisted()) && !Integer.valueOf(1).equals(binding.getIsInternal())) {
            throw new BusinessException(409, "供应商已列入黑名单，不能发起付款");
        }
        if (binding.getPartnerStatus() != null && binding.getPartnerStatus() != 1) {
            throw new BusinessException(409, "供应商已停用，不能发起付款");
        }
        if (!binding.isBound()) {
            return;
        }
        if (!"ACTIVE".equals(binding.getCooperationStatus())) {
            throw new BusinessException(409, "供应商在该法人下的合作已停用，不能发起付款");
        }
        MasterPartnerInternalClient.BankAccount account = binding.getDefaultBankAccount();
        if (account != null) {
            log.info("供应商付款读取默认收款银行快照: tenantId={}, partnerId={}, bankName={}, accountNoTail={}",
                    tenantId, partnerId, account.getBankName(), maskAccountTail(account.getAccountNo()));
        }
    }

    private MasterPartnerInternalClient.Binding loadBinding(Long tenantId, Long partnerId,
                                                           String legalEntityCode, String roleCode) {
        if (masterPartnerInternalClient == null || partnerId == null
                || legalEntityCode == null || legalEntityCode.isBlank()) {
            return null;
        }
        try {
            R<MasterPartnerInternalClient.Binding> response = masterPartnerInternalClient.partnerLegalEntityBinding(
                    tenantId, tenantId, partnerId, legalEntityCode, roleCode);
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                return null;
            }
            return response.getData();
        } catch (FeignException exception) {
            log.warn("主数据伙伴准入复核不可用，按降级语义跳过: partnerId={}, message={}",
                    partnerId, exception.getMessage());
            return null;
        }
    }

    private String maskTaxNo(String taxNo) {
        if (taxNo == null || taxNo.isBlank()) {
            return null;
        }
        return taxNo.length() <= 4 ? "****" : "****" + taxNo.substring(taxNo.length() - 4);
    }

    private String maskAccountTail(String accountNo) {
        if (accountNo == null || accountNo.isBlank()) {
            return null;
        }
        return accountNo.length() <= 4 ? "****" : "****" + accountNo.substring(accountNo.length() - 4);
    }
}
