package com.omni.sales.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Sales 使用的 Finance 内部契约客户端（应收逾期摘要校验）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-finance", contextId = "salesFinanceInternalClient",
        configuration = FinanceInternalClient.FeignConfig.class)
public interface FinanceInternalClient {

    /**
     * 查询伙伴在指定法人的逾期未清摘要。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @return 逾期摘要
     */
    @GetMapping("/api/internal/finance/ar/overdue-summary")
    R<OverdueSummary> overdueSummary(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("partnerId") Long partnerId);

    /**
     * 预检并冻结订单净额。
     *
     * @param tenantId 租户请求头
     * @param request  冻结请求
     * @return 冻结结果
     */
    @PostMapping("/api/internal/finance/credit/precheck-and-freeze")
    R<CreditFreezeResult> precheckAndFreeze(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestBody CreditFreezeRequest request);

    /**
     * 解冻（部分/全额）。
     *
     * @param tenantId 租户请求头
     * @param request  解冻请求
     * @return 解冻结果
     */
    @PostMapping("/api/internal/finance/credit/unfreeze")
    R<CreditFreezeResult> unfreeze(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestBody CreditFreezeRequest request);

    /** 信控预检/冻结请求。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class CreditFreezeRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 伙伴 ID。 */
        private Long partnerId;
        /** 我方法人编码。 */
        private String legalEntityCode;
        /** 币种。 */
        private String currencyCode;
        /** 角色编码。 */
        private String roleCode;
        /** 金额。 */
        private BigDecimal amount;
        /** 来源类型。 */
        private String sourceType;
        /** 来源 ID。 */
        private Long sourceId;
        /** 关联销售订单 ID。 */
        private Long orderId;
        /** 来源编号。 */
        private String sourceNo;
        /** 幂等键。 */
        private String actionId;
        /** 备注。 */
        private String remark;
    }

    /** 信控预检/冻结结果。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class CreditFreezeResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean allowed;
        private boolean managed;
        private String reason;
        private Long poolId;
        private Long ledgerId;
        private String actionId;
        private boolean replayed;
        private String availableAmount;
        private String frozenAmount;
    }

    /** 应收逾期摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class OverdueSummary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 逾期未清笔数。 */
        private long overdueCount;
        /** 逾期未清总金额（十进制字符串）。 */
        private String overdueAmount;
        /** 最长逾期天数。 */
        private long maxOverdueDays;
        /** 是否触发下单拦截。 */
        private boolean blockTriggered;
        /** 宽限天数。 */
        private int graceDays;
        /** 命中的账期层级。 */
        private String ruleLevel;
    }

    /** Feign 内部认证配置（非全局 @Configuration，仅作用于本客户端子上下文）。 */
    class FeignConfig {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory    请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor salesFinanceTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
