package com.omni.procurement.client;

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

import java.io.Serial;
import java.io.Serializable;

/**
 * Finance 预算承诺内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-finance", contextId = "procurementFinanceBudgetClient",
        configuration = FinanceBudgetClient.FeignConfig.class)
public interface FinanceBudgetClient {

    /**
     * 占用预算。
     *
     * @param tenantIdHeader 租户请求头
     * @param tenantId 租户参数
     * @param command 承诺命令
     * @return 承诺视图
     */
    @PostMapping("/api/internal/finance/budgets/commit")
    R<Commitment> commit(
            @RequestHeader("X-Tenant-Id") Long tenantIdHeader,
            @RequestParam("tenantId") Long tenantId,
            @RequestBody CommitCommand command);

    /**
     * 释放预算。
     *
     * @param tenantIdHeader 租户请求头
     * @param tenantId 租户参数
     * @param sourceActionId 来源动作
     * @return 承诺视图
     */
    @PostMapping("/api/internal/finance/budgets/release")
    R<Commitment> release(
            @RequestHeader("X-Tenant-Id") Long tenantIdHeader,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("sourceActionId") String sourceActionId);

    /** 预算承诺命令。 */
    class CommitCommand implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String ledgerCode;
        private String budgetCode;
        private String periodCode;
        private String sourceActionId;
        private java.math.BigDecimal amount;

        public String getLedgerCode() { return ledgerCode; }
        public void setLedgerCode(String ledgerCode) { this.ledgerCode = ledgerCode; }
        public String getBudgetCode() { return budgetCode; }
        public void setBudgetCode(String budgetCode) { this.budgetCode = budgetCode; }
        public String getPeriodCode() { return periodCode; }
        public void setPeriodCode(String periodCode) { this.periodCode = periodCode; }
        public String getSourceActionId() { return sourceActionId; }
        public void setSourceActionId(String sourceActionId) { this.sourceActionId = sourceActionId; }
        public java.math.BigDecimal getAmount() { return amount; }
        public void setAmount(java.math.BigDecimal amount) { this.amount = amount; }
    }

    /** 预算承诺视图。 */
    class Commitment implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String sourceActionId;
        private String budgetCode;
        private String amount;
        private String status;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getSourceActionId() { return sourceActionId; }
        public void setSourceActionId(String sourceActionId) { this.sourceActionId = sourceActionId; }
        public String getBudgetCode() { return budgetCode; }
        public void setBudgetCode(String budgetCode) { this.budgetCode = budgetCode; }
        public String getAmount() { return amount; }
        public void setAmount(String amount) { this.amount = amount; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignConfig {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor procurementFinanceInternalInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
