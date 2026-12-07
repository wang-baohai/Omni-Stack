package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Manufacturing 在制成本内部客户端（C-20）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-manufacturing", contextId = "financeManufacturingWip",
        configuration = ManufacturingInternalClient.FeignSupport.class)
public interface ManufacturingInternalClient {

    /**
     * 查询期间在制汇总。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param period 期间 yyyy-MM
     * @param legalEntityCode 账簿法人
     * @param asOfDate 含当日的会计截止
     * @return 在制汇总
     */
    @GetMapping("/api/internal/manufacturing/wip-summary")
    R<WipSummaryView> wipSummary(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("period") String period,
            @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("asOfDate") String asOfDate);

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
        public RequestInterceptor financeManufacturingInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 在制汇总视图。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class WipSummaryView {
        private Long tenantId;
        private String period;
        private String scope;
        private String legalEntityCode;
        private String asOfDate;
        private String basis;
        private String watermark;
        private Integer sourceGapCount;
        private String totalMaterialCost;
        private String totalCollectedCost;
        private String totalAllocatedCost;
        private String totalEndingWip;
        private Integer pendingCostCount;
    }
}
