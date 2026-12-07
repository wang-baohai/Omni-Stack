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
import java.math.BigDecimal;

/**
 * CRM 商机内部客户端（C-06）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-crm", contextId = "salesCrmClient",
        configuration = CrmInternalClient.FeignConfig.class)
public interface CrmInternalClient {

    /**
     * 读取商机摘要。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param id 商机 ID
     * @return 商机摘要
     */
    @GetMapping("/api/internal/crm/opportunities/{id}")
    R<OpportunitySummary> opportunity(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("id") Long id);

    /** 商机摘要。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class OpportunitySummary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String opportunityNo;
        private String name;
        private Long customerId;
        private String status;
        private Long stageId;
        private Integer version;
        private BigDecimal amount;
        private String currencyCode;
        private Long ownerUserId;
        private Long ownerUnitId;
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
        public RequestInterceptor salesCrmTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
