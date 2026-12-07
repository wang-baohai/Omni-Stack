package com.omni.auth.controller.internal;

import com.omni.auth.service.InternalWorkflowIdentityService;
import com.omni.common.core.internal.InternalCandidateRequest;
import com.omni.common.core.internal.InternalIdentityUserDTO;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalRoleDTO;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 工作流身份内部 API。
 * <p>仅通过内部令牌访问，所有查询显式携带租户。</p>
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/internal/workflow-identity")
@RequiredArgsConstructor
public class InternalWorkflowIdentityController {

    /** 工作流身份查询服务 */
    private final InternalWorkflowIdentityService identityService;

    /**
     * 查询租户内启用用户。
     *
     * @param tenantId 租户 ID
     * @param keyword  用户名或昵称关键字
     * @return 用户列表
     */
    @GetMapping("/users")
    public R<List<InternalIdentityUserDTO>> listUsers(@RequestParam Long tenantId,
                                                      @RequestParam(required = false) String keyword) {
        return R.ok(identityService.listUsers(tenantId, keyword));
    }

    /**
     * 查询租户内启用角色。
     *
     * @param tenantId 租户 ID
     * @return 角色列表
     */
    @GetMapping("/roles")
    public R<List<InternalRoleDTO>> listRoles(@RequestParam Long tenantId) {
        return R.ok(identityService.listRoles(tenantId));
    }

    /**
     * 校验租户内启用角色。
     *
     * @param tenantId 租户 ID
     * @param roleCode 角色编码
     * @return 是否存在
     */
    @GetMapping("/roles/validate")
    public R<Boolean> validateRole(@RequestParam Long tenantId,
                                   @RequestParam String roleCode) {
        return R.ok(identityService.roleExists(tenantId, roleCode));
    }

    /**
     * 查询启用组织树节点。
     *
     * @param tenantId 租户 ID
     * @return 组织列表
     */
    @GetMapping("/orgs/tree")
    public R<List<InternalOrgDTO>> listOrgTree(@RequestParam Long tenantId) {
        return R.ok(identityService.listOrgTree(tenantId));
    }

    /**
     * 查询用户主组织。
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @return 主组织
     */
    @GetMapping("/orgs/primary")
    public R<InternalOrgDTO> primaryOrg(@RequestParam Long userId,
                                        @RequestParam Long tenantId) {
        return R.ok(identityService.getPrimaryOrg(userId, tenantId));
    }

    /**
     * 查询父组织。
     *
     * @param unitId   组织单元 ID
     * @param tenantId 租户 ID
     * @return 父组织
     */
    @GetMapping("/orgs/parent")
    public R<InternalOrgDTO> parentOrg(@RequestParam Long unitId,
                                       @RequestParam Long tenantId) {
        return R.ok(identityService.getParentOrg(unitId, tenantId));
    }

    /**
     * 向上查找指定类型的组织。
     *
     * @param unitId   组织单元 ID
     * @param type     目标类型
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/orgs/parent-by-type")
    public R<InternalOrgDTO> parentByType(@RequestParam Long unitId,
                                          @RequestParam String type,
                                          @RequestParam Long tenantId) {
        return R.ok(identityService.findParentByType(unitId, type, tenantId));
    }

    /**
     * 按编码查找直属子组织。
     *
     * @param unitId   父组织 ID
     * @param code     组织编码
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/orgs/child-by-code")
    public R<InternalOrgDTO> childByCode(@RequestParam Long unitId,
                                         @RequestParam String code,
                                         @RequestParam Long tenantId) {
        return R.ok(identityService.findChildByCode(unitId, code, tenantId));
    }

    /**
     * 按编码查找同级组织。
     *
     * @param unitId   当前组织 ID
     * @param code     组织编码
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/orgs/sibling-by-code")
    public R<InternalOrgDTO> siblingByCode(@RequestParam Long unitId,
                                           @RequestParam String code,
                                           @RequestParam Long tenantId) {
        return R.ok(identityService.findSiblingByCode(unitId, code, tenantId));
    }

    /**
     * 按编码查找启用部门。
     *
     * @param code     组织编码
     * @param tenantId 租户 ID
     * @return 匹配组织
     */
    @GetMapping("/orgs/dept-by-code")
    public R<InternalOrgDTO> deptByCode(@RequestParam String code,
                                        @RequestParam Long tenantId) {
        return R.ok(identityService.findDeptByCode(code, tenantId));
    }

    /**
     * 查询组织子树 ID。
     *
     * @param unitId   组织单元 ID
     * @param tenantId 租户 ID
     * @return 组织 ID 列表
     */
    @GetMapping("/orgs/subtree")
    public R<List<Long>> subtree(@RequestParam Long unitId,
                                 @RequestParam Long tenantId) {
        return R.ok(identityService.listSubtreeIds(unitId, tenantId));
    }

    /**
     * 查询用户启用角色编码。
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @return 角色编码列表
     */
    @GetMapping("/users/{userId}/roles")
    public R<List<String>> userRoles(@PathVariable Long userId,
                                     @RequestParam Long tenantId) {
        return R.ok(identityService.listUserRoleCodes(userId, tenantId));
    }

    /**
     * 解析审批候选人。
     *
     * @param request 候选人请求
     * @return 用户详情列表
     */
    @PostMapping("/candidates")
    public R<List<InternalIdentityUserDTO>> candidates(@RequestBody InternalCandidateRequest request) {
        return R.ok(identityService.resolveCandidates(request));
    }
}
