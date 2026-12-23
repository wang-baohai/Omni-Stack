package com.omni.procurement.client;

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

/**
 * Procurement 使用的 Master 内部契约客户端（供应商准入与法人绑定复核）。
 * <p>独立 supply-chain 预设未部署 Master 时，来源映射未命中按降级语义跳过；
 * 已映射伙伴在目标法人下的黑名单/停用/绑定状态按失败关闭校验。</p>
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-master", contextId = "procurementMasterClient",
        configuration = MasterInternalClient.FeignConfig.class)
public interface MasterInternalClient {

    /**
     * 按来源键解析映射。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId       租户参数
     * @param domain         来源域
     * @param type           来源类型
     * @param sourceId       来源 ID
     * @return 来源映射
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

    /** 来源映射摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class SourceMapping implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String targetType;
        private Long targetId;
        private String status;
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

    /** Feign 内部认证配置（非全局 @Configuration，仅作用于本客户端子上下文）。 */
    class FeignConfig {
        /**
         * 注入服务间共享认证令牌。
         *
         * @param properties 服务身份配置
         * @param factory    请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor procurementMasterTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
