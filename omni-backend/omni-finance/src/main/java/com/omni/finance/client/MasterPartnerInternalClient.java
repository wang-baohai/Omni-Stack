package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;

/**
 * Finance 使用的 Master 客商内部契约客户端（开票/付款准入与税务/银行快照）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-master", contextId = "financeMasterPartner",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface MasterPartnerInternalClient {

    /**
     * 查询伙伴在指定我方法人、角色下的绑定与默认税务/银行快照。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param partnerId       伙伴 ID
     * @param legalEntityCode 我方法人编码
     * @param roleCode        角色
     * @return 绑定视图
     */
    @GetMapping("/api/internal/master/partners/{id}/legal-entity-binding")
    R<Binding> partnerLegalEntityBinding(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("id") Long partnerId,
            @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("roleCode") String roleCode);

    /**
     * 查询信用共享群组内全部有效伙伴 ID（含母公司/父伙伴）。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param groupId        群组 ID
     * @return 伙伴 ID 列表
     */
    @GetMapping("/api/internal/master/partner-groups/{groupId}/member-ids")
    R<java.util.List<Long>> groupMemberIds(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("groupId") Long groupId);

    /** 客商绑定与三态/快照视图。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class Binding implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long partnerId;
        private Integer partnerStatus;
        private String approvalStatus;
        private String businessStatus;
        private Integer blacklisted;
        private Integer isInternal;
        private boolean bound;
        private String cooperationStatus;
        private String settlementMode;
        private String paymentTermCode;
        private String creditPoolMode;
        private Long creditGroupId;
        private String financeAccountCode;
        private TaxProfile defaultTaxProfile;
        private BankAccount defaultBankAccount;

        public Long getPartnerId() { return partnerId; }
        public void setPartnerId(Long partnerId) { this.partnerId = partnerId; }
        public Integer getPartnerStatus() { return partnerStatus; }
        public void setPartnerStatus(Integer partnerStatus) { this.partnerStatus = partnerStatus; }
        public String getApprovalStatus() { return approvalStatus; }
        public void setApprovalStatus(String approvalStatus) { this.approvalStatus = approvalStatus; }
        public String getBusinessStatus() { return businessStatus; }
        public void setBusinessStatus(String businessStatus) { this.businessStatus = businessStatus; }
        public Integer getBlacklisted() { return blacklisted; }
        public void setBlacklisted(Integer blacklisted) { this.blacklisted = blacklisted; }
        public Integer getIsInternal() { return isInternal; }
        public void setIsInternal(Integer isInternal) { this.isInternal = isInternal; }
        public boolean isBound() { return bound; }
        public void setBound(boolean bound) { this.bound = bound; }
        public String getCooperationStatus() { return cooperationStatus; }
        public void setCooperationStatus(String cooperationStatus) { this.cooperationStatus = cooperationStatus; }
        public String getSettlementMode() { return settlementMode; }
        public void setSettlementMode(String settlementMode) { this.settlementMode = settlementMode; }
        public String getPaymentTermCode() { return paymentTermCode; }
        public void setPaymentTermCode(String paymentTermCode) { this.paymentTermCode = paymentTermCode; }
        public String getCreditPoolMode() { return creditPoolMode; }
        public void setCreditPoolMode(String creditPoolMode) { this.creditPoolMode = creditPoolMode; }
        public Long getCreditGroupId() { return creditGroupId; }
        public void setCreditGroupId(Long creditGroupId) { this.creditGroupId = creditGroupId; }
        public String getFinanceAccountCode() { return financeAccountCode; }
        public void setFinanceAccountCode(String financeAccountCode) { this.financeAccountCode = financeAccountCode; }
        public TaxProfile getDefaultTaxProfile() { return defaultTaxProfile; }
        public void setDefaultTaxProfile(TaxProfile defaultTaxProfile) { this.defaultTaxProfile = defaultTaxProfile; }
        public BankAccount getDefaultBankAccount() { return defaultBankAccount; }
        public void setDefaultBankAccount(BankAccount defaultBankAccount) { this.defaultBankAccount = defaultBankAccount; }
    }

    /** 开票税务档案快照。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class TaxProfile implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String taxNo;
        private String invoiceTitle;
        private String taxpayerType;
        private String registeredAddress;
        private String registeredPhone;
        private String bankName;
        private String bankAccountNo;
        private String invoiceEmail;
        private Integer defaultFlag;
        private Integer status;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getTaxNo() { return taxNo; }
        public void setTaxNo(String taxNo) { this.taxNo = taxNo; }
        public String getInvoiceTitle() { return invoiceTitle; }
        public void setInvoiceTitle(String invoiceTitle) { this.invoiceTitle = invoiceTitle; }
        public String getTaxpayerType() { return taxpayerType; }
        public void setTaxpayerType(String taxpayerType) { this.taxpayerType = taxpayerType; }
        public String getRegisteredAddress() { return registeredAddress; }
        public void setRegisteredAddress(String registeredAddress) { this.registeredAddress = registeredAddress; }
        public String getRegisteredPhone() { return registeredPhone; }
        public void setRegisteredPhone(String registeredPhone) { this.registeredPhone = registeredPhone; }
        public String getBankName() { return bankName; }
        public void setBankName(String bankName) { this.bankName = bankName; }
        public String getBankAccountNo() { return bankAccountNo; }
        public void setBankAccountNo(String bankAccountNo) { this.bankAccountNo = bankAccountNo; }
        public String getInvoiceEmail() { return invoiceEmail; }
        public void setInvoiceEmail(String invoiceEmail) { this.invoiceEmail = invoiceEmail; }
        public Integer getDefaultFlag() { return defaultFlag; }
        public void setDefaultFlag(Integer defaultFlag) { this.defaultFlag = defaultFlag; }
        public Integer getStatus() { return status; }
        public void setStatus(Integer status) { this.status = status; }
    }

    /** 收付款银行账户快照。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class BankAccount implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String accountUsage;
        private String currencyCode;
        private String accountName;
        private String accountNo;
        private String bankName;
        private String bankBranch;
        private String bankCode;
        private String swiftCode;
        private Integer primaryFlag;
        private Integer status;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getAccountUsage() { return accountUsage; }
        public void setAccountUsage(String accountUsage) { this.accountUsage = accountUsage; }
        public String getCurrencyCode() { return currencyCode; }
        public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }
        public String getAccountName() { return accountName; }
        public void setAccountName(String accountName) { this.accountName = accountName; }
        public String getAccountNo() { return accountNo; }
        public void setAccountNo(String accountNo) { this.accountNo = accountNo; }
        public String getBankName() { return bankName; }
        public void setBankName(String bankName) { this.bankName = bankName; }
        public String getBankBranch() { return bankBranch; }
        public void setBankBranch(String bankBranch) { this.bankBranch = bankBranch; }
        public String getBankCode() { return bankCode; }
        public void setBankCode(String bankCode) { this.bankCode = bankCode; }
        public String getSwiftCode() { return swiftCode; }
        public void setSwiftCode(String swiftCode) { this.swiftCode = swiftCode; }
        public Integer getPrimaryFlag() { return primaryFlag; }
        public void setPrimaryFlag(Integer primaryFlag) { this.primaryFlag = primaryFlag; }
        public Integer getStatus() { return status; }
        public void setStatus(Integer status) { this.status = status; }
    }
}
