package com.omni.sales.client;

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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * Master 主数据内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-master", contextId = "salesMasterClient",
        configuration = MasterInternalClient.FeignConfig.class)
public interface MasterInternalClient {

    /**
     * SKU 摘要。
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
     * 伙伴摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 伙伴 ID
     * @return 伙伴摘要
     */
    @GetMapping("/api/internal/master/partners/{id}/summary")
    R<PartnerSummary> partner(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("id") Long id);

    /**
     * 按来源键解析映射。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param domain 来源域
     * @param type 来源类型
     * @param sourceId 来源 ID
     * @return 映射
     */
    @GetMapping("/api/internal/master/source-mappings/resolve")
    R<SourceMapping> resolve(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("domain") String domain,
            @RequestParam("type") String type,
            @RequestParam("sourceId") String sourceId);

    /** SKU 摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class SkuSummary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String skuCode;
        private String skuName;
        private String baseUnit;
        private Integer status;
    }

    /** 伙伴摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class PartnerSummary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String partnerCode;
        private String partnerName;
        private Integer status;
        private List<String> roles;
    }

    /** 来源映射。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class SourceMapping implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String targetType;
        private Long targetId;
        private String status;
    }

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignConfig {
        /**
         * 注入内部令牌。
         *
         * @param properties 服务身份配置
         * @param factory 请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor salesMasterTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
