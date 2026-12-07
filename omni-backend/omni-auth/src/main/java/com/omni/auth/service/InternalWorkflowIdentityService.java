package com.omni.auth.service;

import com.omni.common.core.internal.InternalCandidateRequest;
import com.omni.common.core.internal.InternalIdentityUserDTO;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalRoleDTO;

import java.util.List;

/**
 * 工作流身份内部查询服务。
 * <p>为 {@code omni-workflow} 提供强制租户隔离的用户、组织、角色与候选人查询，
 * 替代其跨库直接 JDBC 读取。</p>
 *
 * @author Omni-Stack Team
 */
public interface InternalWorkflowIdentityService {

    /**
     * 查询租户内启用用户及主组织名称。
     *
     * @param tenantId 租户 ID
     * @param keyword  用户名或昵称关键字，可为空
     * @return 用户列表，最多 100 条
     */
    List<InternalIdentityUserDTO> listUsers(Long tenantId, String keyword);

    /**
     * 查询租户内启用角色。
     *
     * @param tenantId 租户 ID
     * @return 角色列表
     */
    List<InternalRoleDTO> listRoles(Long tenantId);

    /**
     * 查询租户内启用组织树节点。
     *
     * @param tenantId 租户 ID
     * @return 组织列表
     */
    List<InternalOrgDTO> listOrgTree(Long tenantId);

    /**
     * 查询用户主组织。
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @return 主组织，不存在时返回 null
     */
    InternalOrgDTO getPrimaryOrg(Long userId, Long tenantId);

    /**
     * 查询父组织。
     *
     * @param unitId   组织单元 ID
     * @param tenantId 租户 ID
     * @return 父组织，不存在时返回 null
     */
    InternalOrgDTO getParentOrg(Long unitId, Long tenantId);

    /**
     * 向上查找指定类型的组织，包含当前组织。
     *
     * @param unitId   组织单元 ID
     * @param type     目标类型
     * @param tenantId 租户 ID
     * @return 匹配组织，不存在时返回 null
     */
    InternalOrgDTO findParentByType(Long unitId, String type, Long tenantId);

    /**
     * 按编码查找直属子组织。
     *
     * @param parentUnitId 父组织 ID
     * @param code         组织编码
     * @param tenantId     租户 ID
     * @return 匹配组织，不存在时返回 null
     */
    InternalOrgDTO findChildByCode(Long parentUnitId, String code, Long tenantId);

    /**
     * 按编码查找同级组织。
     *
     * @param unitId   当前组织 ID
     * @param code     组织编码
     * @param tenantId 租户 ID
     * @return 匹配组织，不存在时返回 null
     */
    InternalOrgDTO findSiblingByCode(Long unitId, String code, Long tenantId);

    /**
     * 按编码查找启用部门。
     *
     * @param code     组织编码
     * @param tenantId 租户 ID
     * @return 匹配组织，不存在时返回 null
     */
    InternalOrgDTO findDeptByCode(String code, Long tenantId);

    /**
     * 查询组织子树 ID，包含当前组织。
     *
     * @param unitId   组织单元 ID
     * @param tenantId 租户 ID
     * @return 组织 ID 列表
     */
    List<Long> listSubtreeIds(Long unitId, Long tenantId);

    /**
     * 校验租户内启用角色。
     *
     * @param tenantId 租户 ID
     * @param roleCode 角色编码
     * @return 存在且启用时返回 true
     */
    boolean roleExists(Long tenantId, String roleCode);

    /**
     * 查询用户启用角色编码。
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @return 角色编码列表
     */
    List<String> listUserRoleCodes(Long userId, Long tenantId);

    /**
     * 解析审批候选人。
     *
     * @param request 候选人请求
     * @return 启用用户详情列表
     */
    List<InternalIdentityUserDTO> resolveCandidates(InternalCandidateRequest request);
}
