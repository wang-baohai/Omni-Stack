package com.omni.inventory.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** 通过 Master 的受控接口解析库存移动的业务身份。 */
@FeignClient(name = "omni-master", contextId = "inventoryMasterIdentity",
        configuration = MasterInventoryIdentityClient.InternalAuth.class)
public interface MasterInventoryIdentityClient {

    /**
     * 查询租户中的法人及 SKU 身份。
     *
     * @param headerTenantId 显式租户请求头
     * @param tenantId 查询租户
     * @param legalEntityCode 法人编码
     * @param skuCode SKU 编码
     * @return 主数据标识及法人本位币
     */
    @GetMapping("/api/internal/master/inventory-identity")
    R<Identity> resolve(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                        @RequestParam("tenantId") Long tenantId,
                        @RequestParam("legalEntityCode") String legalEntityCode,
                        @RequestParam("skuCode") String skuCode);

    /** 一次核对本批所有 SKU 和同一库存法人。 */
    @GetMapping("/api/internal/master/inventory-opening-scope")
    R<InventoryOpeningContracts.MasterScope> openingScope(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("skuCodes") List<String> skuCodes);

    /** Master 返回的权威标识。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Identity(Long tenantId, Long legalEntityId, String legalEntityCode,
                    String baseCurrency, Long skuId, String skuCode) {
    }

    /** 当前客户端的内部认证配置。 */
    class InternalAuth {
        /**
         * 注入内部令牌与 Trace 请求头。
         *
         * @param properties 内部认证配置
         * @param factory 请求头工厂
         * @return 当前客户端的请求拦截器
         */
        @Bean
        public RequestInterceptor inventoryMasterTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
