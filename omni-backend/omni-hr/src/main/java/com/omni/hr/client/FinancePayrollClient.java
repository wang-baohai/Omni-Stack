package com.omni.hr.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.ApprovedPayrollNet;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import com.omni.hr.dto.HrDtos;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Finance 工资交接内部客户端（C-19）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-finance", contextId = "hrPayrollHandoff",
        configuration = FinancePayrollClient.FeignSupport.class)
public interface FinancePayrollClient {

    /**
     * 交接工资批次过账。
     *
     * @param tenantId 租户
     * @param request 交接请求
     * @return 凭证结果
     */
    @PostMapping("/api/internal/finance/payroll-batches")
    R<VoucherResult> handoff(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestParam("tenantId") Long tenantParam,
            @RequestBody PayrollHandoffBody request);

    /** 以原 C-19 交接动作查询用于工资工作台的财务状态。 */
    @GetMapping("/api/internal/finance/payroll-payments/status")
    R<HrDtos.PayrollPaymentStatus> paymentStatus(@RequestHeader("X-Tenant-Id") Long tenantId,
                                                  @RequestParam("tenantId") Long tenantParam,
                                                  @RequestParam("batchKey") String batchKey,
                                                  @RequestParam("handoffActionId") String handoffActionId);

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
        public RequestInterceptor hrFinanceInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 交接请求。 */
    @Data
    class PayrollHandoffBody implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String legalEntityCode;
        private String batchKey;
        private String handoffActionId;
        private String period;
        private String currencyCode;
        private BigDecimal totalAmount;
        private ApprovedPayrollNet approvedNet;
    }

    /** 凭证结果。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class VoucherResult implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String voucherNo;
        private String status;
    }
}
