package com.omni.master.client;

import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Finance 内部引用统计客户端，供伙伴停用前置校验。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-finance", contextId = "masterFinanceInternalClient",
        configuration = FinanceInternalClient.FeignConfig.class)
public interface FinanceInternalClient {

    /**
     * 统计伙伴未清应收数量。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param partnerId      伙伴 ID
     * @return 未清应收数量
     */
    @GetMapping("/api/internal/finance/ar/open-count-by-partner")
    R<Long> openArCountByPartner(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("partnerId") Long partnerId);

    /** Feign 内部认证配置（非全局 @Configuration，仅作用于本客户端子上下文）。 */
    class FeignConfig {
        /**
         * 注入内部服务令牌。
         *
         * @param properties 服务身份配置
         * @param factory    请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor masterFinanceTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
