package com.omni.hr.client;

import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalUserDTO;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Auth 身份与组织内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-auth", contextId = "hrAuthInternalClient",
        configuration = AuthInternalClient.FeignConfig.class)
public interface AuthInternalClient {

    /**
     * 查询租户内用户。
     *
     * @param id 用户 ID
     * @param tenantId 租户 ID
     * @return 用户信息
     */
    @GetMapping("/internal/users/{id}")
    R<InternalUserDTO> getUser(@PathVariable("id") Long id,
                               @RequestParam("tenantId") Long tenantId);

    /**
     * 查询租户内组织。
     *
     * @param id 组织 ID
     * @param tenantId 租户 ID
     * @return 组织信息
     */
    @GetMapping("/internal/orgs/{id}")
    R<InternalOrgDTO> getOrg(@PathVariable("id") Long id,
                             @RequestParam("tenantId") Long tenantId);

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignConfig {
        /**
         * 注入服务间认证头。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor hrAuthInternalInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
