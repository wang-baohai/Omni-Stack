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

    /**
     * 查询伙伴在指定我方法人、角色下的绑定与三态状态。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param partnerId       伙伴 ID
     * @param legalEntityCode 我方法人编码
     * @param roleCode        角色
     * @return 绑定视图
     */
    @GetMapping("/api/internal/master/partners/{id}/legal-entity-binding")
    R<PartnerLegalEntityBinding> partnerLegalEntityBinding(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("id") Long partnerId,
            @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("roleCode") String roleCode);

    /**
     * 校验用户对指定法人的访问授权。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param userId          用户 ID
     * @param legalEntityCode 我方法人编码
     * @return 是否可访问
     */
    @GetMapping("/api/internal/master/legal-entities/access-by-code")
    R<Boolean> legalEntityAccess(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("userId") Long userId,
            @RequestParam("legalEntityCode") String legalEntityCode);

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
        private String approvalStatus;
        private String businessStatus;
        private Integer blacklisted;
        private Integer isInternal;
        private List<String> roles;
    }

    /** 伙伴法人绑定与三态摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class PartnerLegalEntityBinding implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long partnerId;
        private Integer partnerStatus;
        private String approvalStatus;
        private String businessStatus;
        private Integer blacklisted;
        private Integer isInternal;
        private boolean bound;
        private String cooperationStatus;
        private String settlementMode;
        private String paymentTermCode;
        private String creditPoolMode;
        private Long creditGroupId;
        private String financeAccountCode;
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

    /** Feign 内部认证配置（非全局 @Configuration，仅作用于本客户端子上下文）。 */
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
