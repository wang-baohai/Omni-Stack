package com.omni.master.client;

import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.result.R;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Auth 内部组织与角色客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-auth", contextId = "masterAuthInternalClient",
        configuration = AuthInternalClient.FeignConfig.class)
public interface AuthInternalClient {

    /**
     * 查询用户主组织。
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @return 主组织
     */
    @GetMapping("/internal/workflow-identity/orgs/primary")
    R<InternalOrgDTO> primaryOrg(@RequestParam("userId") Long userId,
                                 @RequestParam("tenantId") Long tenantId);

    /**
     * 查询父组织。
     *
     * @param unitId   组织 ID
     * @param tenantId 租户 ID
     * @return 父组织
     */
    @GetMapping("/internal/workflow-identity/orgs/parent")
    R<InternalOrgDTO> parentOrg(@RequestParam("unitId") Long unitId,
                                @RequestParam("tenantId") Long tenantId);

    /**
     * 查询租户内组织。
     *
     * @param id       组织 ID
     * @param tenantId 租户 ID
     * @return 组织信息
     */
    @GetMapping("/internal/orgs/{id}")
    R<InternalOrgDTO> org(@PathVariable("id") Long id,
                          @RequestParam("tenantId") Long tenantId);

    /**
     * 查询用户启用角色编码。
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @return 角色编码列表
     */
    @GetMapping("/internal/workflow-identity/users/{userId}/roles")
    R<List<String>> userRoles(@PathVariable("userId") Long userId,
                              @RequestParam("tenantId") Long tenantId);

    /**
     * Feign 内部认证配置。
     */
    @Configuration
    class FeignConfig {
        /**
         * 注入内部服务令牌。
         *
         * @param token 内部 API 令牌
         * @return Feign 请求拦截器
         */
        @Bean
        public RequestInterceptor internalTokenInterceptor(
                @Value("${omni.internal.api.token:}") String token) {
            return template -> {
                if (StringUtils.hasText(token)) {
                    template.header("X-Internal-Token", token);
                }
            };
        }
    }
}
