package com.omni.manufacturing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Master SKU 内部摘要客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-master", contextId = "manufacturingMasterClient",
        configuration = MasterInternalClient.FeignConfig.class)
public interface MasterInternalClient {

    /**
     * 查询 SKU 摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id SKU ID
     * @return SKU 摘要
     */
    @GetMapping("/api/internal/master/skus/{id}/summary")
    R<SkuSummary> sku(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("id") Long id);

    /**
     * 查询既有采购物料来源映射。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param domain 来源域
     * @param type 来源类型
     * @param sourceId 来源键
     * @return 已激活的 SKU 映射
     */
    @GetMapping("/api/internal/master/source-mappings/resolve")
    R<SourceMapping> resolve(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("domain") String domain,
            @RequestParam("type") String type,
            @RequestParam("sourceId") String sourceId);

    /** 来源映射。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record SourceMapping(String targetType, Long targetId, String status) {
    }


    /** SKU 摘要。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class SkuSummary {
        private Long id;
        private String skuCode;
        private String skuName;
        private String baseUnit;
        private String status;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getSkuCode() { return skuCode; }
        public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
        public String getSkuName() { return skuName; }
        public void setSkuName(String skuName) { this.skuName = skuName; }
        public String getBaseUnit() { return baseUnit; }
        public void setBaseUnit(String baseUnit) { this.baseUnit = baseUnit; }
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
        public RequestInterceptor manufacturingMasterInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
