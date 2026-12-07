package com.omni.manufacturing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.util.List;

/**
 * Finance 内部过账客户端（生产报废与工序成本）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-finance", contextId = "manufacturingFinancePosting",
        configuration = FinancePostingClient.FeignSupport.class)
public interface FinancePostingClient {

    /**
     * 幂等过账。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param request 过账请求
     * @return 凭证
     */
    @PostMapping("/api/internal/finance/postings")
    R<VoucherResult> post(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestBody PostingBody request);

    /** 以冻结的工序快照申请费用吸收，分录由 Finance 决定。 */
    @PostMapping("/api/internal/finance/manufacturing/operation-cost")
    R<VoucherResult> postOperationCost(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                                       @RequestParam("tenantId") Long tenantId,
                                       @RequestBody OperationCostBody request);

    /** 工序吸收成本的内部请求，金额和工时按十进制字符串传输。 */
    record OperationCostBody(String ledgerCode, String legalEntityCode, String currencyCode, String sourceActionId,
                             String workOrderNo, Long operationId, Long rateId, String businessDate, String minutes,
                             String ratePerHour, String amount, String rateApprovalRef) {
    }

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignSupport {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor manufacturingFinanceInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 过账请求体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class PostingBody {
        private String ledgerCode;
        private String legalEntityCode;
        private String sourceDomain;
        private String sourceActionId;
        private String postingType;
        private String businessDate;
        private String currencyCode;
        private String memo;
        private List<PostingLine> lines;

        public String getLedgerCode() { return ledgerCode; }
        public void setLedgerCode(String ledgerCode) { this.ledgerCode = ledgerCode; }
        public String getLegalEntityCode() { return legalEntityCode; }
        public void setLegalEntityCode(String legalEntityCode) {
            this.legalEntityCode = legalEntityCode;
        }
        public String getSourceDomain() { return sourceDomain; }
        public void setSourceDomain(String sourceDomain) { this.sourceDomain = sourceDomain; }
        public String getSourceActionId() { return sourceActionId; }
        public void setSourceActionId(String sourceActionId) {
            this.sourceActionId = sourceActionId;
        }
        public String getPostingType() { return postingType; }
        public void setPostingType(String postingType) { this.postingType = postingType; }
        public String getBusinessDate() { return businessDate; }
        public void setBusinessDate(String businessDate) { this.businessDate = businessDate; }
        public String getCurrencyCode() { return currencyCode; }
        public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }
        public String getMemo() { return memo; }
        public void setMemo(String memo) { this.memo = memo; }
        public List<PostingLine> getLines() { return lines; }
        public void setLines(List<PostingLine> lines) { this.lines = lines; }
    }

    /** 过账分录体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class PostingLine {
        private String accountCode;
        private BigDecimal debit;
        private BigDecimal credit;
        private String sourceDocumentId;
        private String sourceLineId;
        private String memo;

        public String getAccountCode() { return accountCode; }
        public void setAccountCode(String accountCode) { this.accountCode = accountCode; }
        public BigDecimal getDebit() { return debit; }
        public void setDebit(BigDecimal debit) { this.debit = debit; }
        public BigDecimal getCredit() { return credit; }
        public void setCredit(BigDecimal credit) { this.credit = credit; }
        public String getSourceDocumentId() { return sourceDocumentId; }
        public void setSourceDocumentId(String sourceDocumentId) {
            this.sourceDocumentId = sourceDocumentId;
        }
        public String getSourceLineId() { return sourceLineId; }
        public void setSourceLineId(String sourceLineId) { this.sourceLineId = sourceLineId; }
        public String getMemo() { return memo; }
        public void setMemo(String memo) { this.memo = memo; }
    }

    /** 凭证结果。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class VoucherResult {
        private Long id;
        private String voucherNo;
        private String status;
        private String ruleVersion;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getVoucherNo() { return voucherNo; }
        public void setVoucherNo(String voucherNo) { this.voucherNo = voucherNo; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getRuleVersion() { return ruleVersion; }
        public void setRuleVersion(String ruleVersion) { this.ruleVersion = ruleVersion; }
    }
}
