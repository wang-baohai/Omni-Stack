package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/** Master 库存移动身份校验客户端。 */
@FeignClient(name = "omni-master", contextId = "financeMasterInventoryIdentity",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface MasterInventoryIdentityClient {

    /**
     * 从 Master 核对显式租户下的库存法人和 SKU。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 查询租户
     * @param legalEntityCode 法人编码
     * @param skuCode SKU 编码
     * @return 有效身份和法人本位币
     */
    @GetMapping("/api/internal/master/inventory-identity")
    R<Identity> resolve(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                        @RequestParam("tenantId") Long tenantId,
                        @RequestParam("legalEntityCode") String legalEntityCode,
                        @RequestParam("skuCode") String skuCode);

    /** Master 返回的租户和业务标识。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Identity(Long tenantId, Long legalEntityId, String legalEntityCode,
                    String baseCurrency, Long skuId, String skuCode) {
    }

    /** 当前客户端的内部调用认证。 */
    class InternalAuth {
        /**
         * 创建内部令牌和 Trace 拦截器。
         *
         * @param properties 内部认证配置
         * @param factory 内部请求头工厂
         * @return Feign 拦截器
         */
        @Bean
        public RequestInterceptor financeMasterInventoryInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
