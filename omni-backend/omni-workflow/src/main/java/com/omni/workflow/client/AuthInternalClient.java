package com.omni.workflow.client;

import com.omni.common.core.internal.InternalCandidateRequest;
import com.omni.common.core.internal.InternalIdentityUserDTO;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalRoleDTO;
import com.omni.common.core.internal.InternalUserDTO;
import com.omni.common.core.result.R;
import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Auth 工作流身份内部客户端。
 * <p>替代 Workflow 对 {@code omni_auth} 的直接 JDBC 读取。</p>
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-auth", contextId = "workflowAuthInternalClient",
        configuration = AuthInternalClient.FeignConfig.class)
public interface AuthInternalClient {

    /**
     * 查询租户内启用用户。
     *
     * @param tenantId 租户 ID
     * @param keyword  关键字
     * @return 用户列表
     */
    @GetMapping("/internal/workflow-identity/users")
    R<List<InternalIdentityUserDTO>> listUsers(@RequestParam("tenantId") Long tenantId,
                                               @RequestParam(value = "keyword", required = false) String keyword);

    /**
     * 查询租户内启用角色。
     *
     * @param tenantId 租户 ID
     * @return 角色列表
     */
    @GetMapping("/internal/workflow-identity/roles")
    R<List<InternalRoleDTO>> listRoles(@RequestParam("tenantId") Long tenantId);

    /**
     * 校验角色。
     *
     * @param tenantId 租户 ID
     * @param roleCode 角色编码
     * @return 是否存在
     */
    @GetMapping("/internal/workflow-identity/roles/validate")
    R<Boolean> validateRole(@RequestParam("tenantId") Long tenantId,
                            @RequestParam("roleCode") String roleCode);

    /**
     * 查询组织树。
     *
     * @param tenantId 租户 ID
     * @return 组织列表
     */
    @GetMapping("/internal/workflow-identity/orgs/tree")
    R<List<InternalOrgDTO>> listOrgTree(@RequestParam("tenantId") Long tenantId);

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
     * 向上查找指定类型组织。
     *
     * @param unitId   组织 ID
     * @param type     类型
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/internal/workflow-identity/orgs/parent-by-type")
    R<InternalOrgDTO> parentByType(@RequestParam("unitId") Long unitId,
                                   @RequestParam("type") String type,
                                   @RequestParam("tenantId") Long tenantId);

    /**
     * 按编码查找直属子组织。
     *
     * @param unitId   父组织 ID
     * @param code     编码
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/internal/workflow-identity/orgs/child-by-code")
    R<InternalOrgDTO> childByCode(@RequestParam("unitId") Long unitId,
                                  @RequestParam("code") String code,
                                  @RequestParam("tenantId") Long tenantId);

    /**
     * 按编码查找同级组织。
     *
     * @param unitId   当前组织 ID
     * @param code     编码
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/internal/workflow-identity/orgs/sibling-by-code")
    R<InternalOrgDTO> siblingByCode(@RequestParam("unitId") Long unitId,
                                    @RequestParam("code") String code,
                                    @RequestParam("tenantId") Long tenantId);

    /**
     * 按编码查找部门。
     *
     * @param code     编码
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/internal/workflow-identity/orgs/dept-by-code")
    R<InternalOrgDTO> deptByCode(@RequestParam("code") String code,
                                 @RequestParam("tenantId") Long tenantId);

    /**
     * 查询组织子树 ID。
     *
     * @param unitId   组织 ID
     * @param tenantId 租户 ID
     * @return 组织 ID 列表
     */
    @GetMapping("/internal/workflow-identity/orgs/subtree")
    R<List<Long>> subtree(@RequestParam("unitId") Long unitId,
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
     * 解析审批候选人。
     *
     * @param request 候选人请求
     * @return 用户详情列表
     */
    @PostMapping("/internal/workflow-identity/candidates")
    R<List<InternalIdentityUserDTO>> candidates(@RequestBody InternalCandidateRequest request);

    /**
     * 批量查询用户昵称与基础信息。
     *
     * @param ids      用户 ID，逗号分隔
     * @param tenantId 租户 ID
     * @return 用户列表
     */
    @GetMapping("/internal/users/batch")
    R<List<InternalUserDTO>> users(@RequestParam("ids") String ids,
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
