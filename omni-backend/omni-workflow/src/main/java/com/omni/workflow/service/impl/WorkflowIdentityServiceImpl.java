package com.omni.workflow.service.impl;

import com.omni.common.core.internal.InternalCandidateRequest;
import com.omni.common.core.internal.InternalIdentityUserDTO;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalRoleDTO;
import com.omni.workflow.client.AuthInternalClient;
import com.omni.workflow.dto.IdentityRoleVO;
import com.omni.workflow.dto.IdentityUserVO;
import com.omni.workflow.dto.OrgTreeNodeVO;
import com.omni.workflow.dto.ResolvePreviewRequest;
import com.omni.workflow.dto.ResolvePreviewResult;
import com.omni.workflow.service.WorkflowIdentityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流身份查询服务实现。
 * <p>通过 Auth 内部契约读取用户、角色和组织，不再跨库直接查询 {@code omni_auth}。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowIdentityServiceImpl implements WorkflowIdentityService {

    private final AuthInternalClient authInternalClient;

    /** {@inheritDoc} */
    @Override
    public List<IdentityUserVO> listUsers(Long tenantId, String keyword) {
        try {
            List<InternalIdentityUserDTO> users = authInternalClient.listUsers(tenantId, keyword).getData();
            if (users == null) {
                return Collections.emptyList();
            }
            return users.stream()
                    .map(user -> IdentityUserVO.builder()
                            .userId(user.getUserId())
                            .username(user.getUsername())
                            .nickname(user.getNickname())
                            .unitId(user.getUnitId())
                            .unitName(user.getUnitName())
                            .build())
                    .toList();
        } catch (RuntimeException e) {
            log.warn("查询用户列表失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<IdentityRoleVO> listRoles(Long tenantId) {
        try {
            List<InternalRoleDTO> roles = authInternalClient.listRoles(tenantId).getData();
            if (roles == null) {
                return Collections.emptyList();
            }
            return roles.stream()
                    .map(role -> IdentityRoleVO.builder()
                            .id(role.getId())
                            .roleCode(role.getRoleCode())
                            .roleName(role.getRoleName())
                            .dataScope(role.getDataScope())
                            .build())
                    .toList();
        } catch (RuntimeException e) {
            log.warn("查询角色列表失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<OrgTreeNodeVO> getOrgTree(Long tenantId) {
        List<OrgTreeNodeVO> allNodes = getAllUnits(tenantId);

        // 构建树
        Map<Long, OrgTreeNodeVO> nodeMap = new LinkedHashMap<>();
        allNodes.forEach(n -> nodeMap.put(n.getId(), n));

        List<OrgTreeNodeVO> roots = new ArrayList<>();
        for (OrgTreeNodeVO node : allNodes) {
            if (node.getParentId() == null || node.getParentId() == 0) {
                roots.add(node);
            } else {
                OrgTreeNodeVO parent = nodeMap.get(node.getParentId());
                if (parent != null) {
                    if (parent.getChildren() == null) {
                        parent.setChildren(new ArrayList<>());
                    }
                    parent.getChildren().add(node);
                } else {
                    roots.add(node);
                }
            }
        }
        return roots;
    }

    /** {@inheritDoc} */
    @Override
    public List<OrgTreeNodeVO> getUnitOptions(Long tenantId) {
        return getOrgTree(tenantId);
    }

    /** {@inheritDoc} */
    @Override
    public ResolvePreviewResult resolvePreview(ResolvePreviewRequest request, Long tenantId) {
        // ABSOLUTE_UNIT 走独立的多组织候选人解析路径（支持多选）
        if ("ABSOLUTE_UNIT".equals(request.getAnchorType())) {
            List<Long> unitIds = extractUnitIds(request.getAnchorParams());
            List<ResolvePreviewResult.CandidateUser> candidates =
                    resolveCandidatesForAbsoluteUnits(request.getRoleCode(), unitIds, tenantId);
            return ResolvePreviewResult.builder()
                    .candidateCount(candidates.size())
                    .candidates(candidates)
                    .build();
        }

        // 解析锚点获取目标组织单元 ID
        Long anchorUnitId = resolveAnchorUnitId(request, tenantId);
        if (anchorUnitId == null) {
            return ResolvePreviewResult.builder()
                    .candidateCount(0)
                    .candidates(Collections.emptyList())
                    .build();
        }

        // 根据角色编码 + 组织范围查询候选人
        String scopeMode = request.getScopeMode() != null ? request.getScopeMode() : "SAME_UNIT";
        List<ResolvePreviewResult.CandidateUser> candidates;

        if ("UNIT_AND_BELOW".equals(scopeMode)) {
            candidates = resolveCandidatesInUnitAndBelow(request.getRoleCode(), anchorUnitId, tenantId);
        } else if ("CHILDREN_ONLY".equals(scopeMode)) {
            candidates = resolveCandidatesInChildrenOnly(request.getRoleCode(), anchorUnitId, tenantId);
        } else {
            candidates = resolveCandidatesInSameUnit(request.getRoleCode(), anchorUnitId, tenantId);
        }

        return ResolvePreviewResult.builder()
                .candidateCount(candidates.size())
                .candidates(candidates)
                .build();
    }

    // ======================== 私有辅助方法 ========================

    /**
     * 查询所有组织单元（扁平列表）。
     */
    private List<OrgTreeNodeVO> getAllUnits(Long tenantId) {
        try {
            List<InternalOrgDTO> orgs = authInternalClient.listOrgTree(tenantId).getData();
            if (orgs == null) {
                return Collections.emptyList();
            }
            return orgs.stream()
                    .map(org -> OrgTreeNodeVO.builder()
                            .id(org.getId())
                            .parentId(org.getParentId())
                            .name(org.getName())
                            .type(org.getType())
                            .unitCode(org.getUnitCode())
                            .status(org.getStatus())
                            .children(null)
                            .build())
                    .toList();
        } catch (RuntimeException e) {
            log.warn("查询组织单元失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 解析锚点获取目标组织单元 ID。
     */
    private Long resolveAnchorUnitId(ResolvePreviewRequest request, Long tenantId) {
        if (request.getAnchorType() == null || request.getSimulateUserId() == null) {
            return null;
        }

        return switch (request.getAnchorType()) {
            case "START_USER_PRIMARY_UNIT" -> getPrimaryUnitId(request.getSimulateUserId(), tenantId);
            case "PARENT_BY_TYPE" -> {
                Long primaryUnit = getPrimaryUnitId(request.getSimulateUserId(), tenantId);
                if (primaryUnit == null) yield null;
                String targetType = request.getAnchorParams() != null
                        ? (String) request.getAnchorParams().get("targetType") : null;
                yield findParentByType(primaryUnit, targetType, tenantId);
            }
            case "CHILD_BY_CODE" -> {
                Long primaryUnit = getPrimaryUnitId(request.getSimulateUserId(), tenantId);
                if (primaryUnit == null) yield null;
                String childCode = request.getAnchorParams() != null
                        ? (String) request.getAnchorParams().get("childCode") : null;
                yield findChildByCode(primaryUnit, childCode, tenantId);
            }
            case "SIBLING_BY_CODE" -> {
                Long primaryUnit = getPrimaryUnitId(request.getSimulateUserId(), tenantId);
                if (primaryUnit == null) yield null;
                String siblingCode = request.getAnchorParams() != null
                        ? (String) request.getAnchorParams().get("siblingCode") : null;
                yield findSiblingByCode(primaryUnit, siblingCode, tenantId);
            }
            case "PARENT_CHILDREN" -> {
                Long primaryUnit = getPrimaryUnitId(request.getSimulateUserId(), tenantId);
                if (primaryUnit == null) yield null;
                String targetType = request.getAnchorParams() != null
                        ? (String) request.getAnchorParams().get("targetType") : null;
                yield findParentByType(primaryUnit, targetType, tenantId);
            }
            case "DEPT_BY_CODE" -> {
                String deptCode = request.getAnchorParams() != null
                        ? (String) request.getAnchorParams().get("deptCode") : null;
                yield findDeptByCode(deptCode, tenantId);
            }
            case "ABSOLUTE_UNIT" -> {
                if (request.getAnchorParams() != null) {
                    Object unitId = request.getAnchorParams().get("unitId");
                    yield unitId != null ? Long.valueOf(unitId.toString()) : null;
                }
                yield null;
            }
            case "PARENT" -> {
                Long primaryUnit = getPrimaryUnitId(request.getSimulateUserId(), tenantId);
                if (primaryUnit == null) yield null;
                yield findParentId(primaryUnit, tenantId);
            }
            case "CHILD_UNIT" -> {
                if (request.getAnchorParams() != null) {
                    Object unitId = request.getAnchorParams().get("unitId");
                    yield unitId != null ? Long.valueOf(unitId.toString()) : null;
                }
                yield null;
            }
            case "SIBLING_UNIT" -> {
                if (request.getAnchorParams() != null) {
                    Object unitId = request.getAnchorParams().get("unitId");
                    yield unitId != null ? Long.valueOf(unitId.toString()) : null;
                }
                yield null;
            }
            default -> null;
        };
    }

    /**
     * 获取用户的主组织单元 ID。
     */
    private Long getPrimaryUnitId(Long userId, Long tenantId) {
        try {
            InternalOrgDTO org = authInternalClient.primaryOrg(userId, tenantId).getData();
            return org == null ? null : org.getId();
        } catch (RuntimeException e) {
            log.warn("查询用户主组织失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 获取指定组织单元的父级组织 ID。
     */
    private Long findParentId(Long unitId, Long tenantId) {
        try {
            InternalOrgDTO org = authInternalClient.parentOrg(unitId, tenantId).getData();
            return org == null ? null : org.getId();
        } catch (RuntimeException e) {
            log.warn("查询父组织失败: unitId={}, error={}", unitId, e.getMessage());
            return null;
        }
    }

    /**
     * 沿组织树向上查找指定类型的父节点。
     */
    private Long findParentByType(Long unitId, String targetType, Long tenantId) {
        if (targetType == null) {
            return unitId;
        }
        try {
            InternalOrgDTO org = authInternalClient.parentByType(unitId, targetType, tenantId).getData();
            return org == null ? null : org.getId();
        } catch (RuntimeException e) {
            log.warn("查找父组织失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 在子节点中查找指定编码的单元。
     */
    private Long findChildByCode(Long parentUnitId, String childCode, Long tenantId) {
        if (childCode == null) {
            return null;
        }
        try {
            InternalOrgDTO org = authInternalClient.childByCode(parentUnitId, childCode, tenantId).getData();
            return org == null ? null : org.getId();
        } catch (RuntimeException e) {
            log.warn("查找子组织失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 查找同父节点下指定编码的兄弟单元。
     */
    private Long findSiblingByCode(Long unitId, String siblingCode, Long tenantId) {
        if (siblingCode == null) {
            return null;
        }
        try {
            InternalOrgDTO org = authInternalClient.siblingByCode(unitId, siblingCode, tenantId).getData();
            return org == null ? null : org.getId();
        } catch (RuntimeException e) {
            log.warn("查找兄弟组织失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 根据编码直接查找部门（全局查找，不依赖当前用户组织）。
     * 用于跨部门审批场景。
     */
    private Long findDeptByCode(String deptCode, Long tenantId) {
        if (deptCode == null) {
            return null;
        }
        try {
            InternalOrgDTO org = authInternalClient.deptByCode(deptCode, tenantId).getData();
            return org == null ? null : org.getId();
        } catch (RuntimeException e) {
            log.warn("按编码查找部门失败: deptCode={}, error={}", deptCode, e.getMessage());
            return null;
        }
    }

    /**
     * 在同一组织单元内查询拥有指定角色的候选人。
     */
    private List<ResolvePreviewResult.CandidateUser> resolveCandidatesInSameUnit(
            String roleCode, Long unitId, Long tenantId) {
        return resolveCandidates(roleCode, "SAME_UNIT", unitId, null, tenantId);
    }

    /**
     * 在指定组织单元及其子单元中查询拥有指定角色的候选人。
     */
    private List<ResolvePreviewResult.CandidateUser> resolveCandidatesInUnitAndBelow(
            String roleCode, Long unitId, Long tenantId) {
        return resolveCandidates(roleCode, "UNIT_AND_BELOW", unitId, null, tenantId);
    }

    /**
     * 在指定组织单元的直属子单元中查询拥有指定角色的候选人。
     * 不包含锚点单元自身，仅在其直接子组织中查找。
     */
    private List<ResolvePreviewResult.CandidateUser> resolveCandidatesInChildrenOnly(
            String roleCode, Long unitId, Long tenantId) {
        return resolveCandidates(roleCode, "CHILDREN_ONLY", unitId, null, tenantId);
    }

    private List<ResolvePreviewResult.CandidateUser> resolveCandidates(
            String roleCode, String scopeMode, Long unitId, List<Long> unitIds, Long tenantId) {
        try {
            InternalCandidateRequest request = new InternalCandidateRequest();
            request.setTenantId(tenantId);
            request.setRoleCode(roleCode);
            request.setScopeMode(scopeMode);
            request.setUnitId(unitId);
            request.setUnitIds(unitIds);
            List<InternalIdentityUserDTO> users = authInternalClient.candidates(request).getData();
            if (users == null) {
                return Collections.emptyList();
            }
            return users.stream()
                    .map(user -> ResolvePreviewResult.CandidateUser.builder()
                            .userId(user.getUserId())
                            .username(user.getUsername())
                            .nickname(user.getNickname())
                            .unitName(user.getUnitName())
                            .build())
                    .toList();
        } catch (RuntimeException e) {
            log.warn("解析候选人失败: scopeMode={}, error={}", scopeMode, e.getMessage());
            return Collections.emptyList();
        }
    }

    // ======================== ABSOLUTE_UNIT 多选专用解析 ========================

    /**
     * 从 anchorParams Map 提取组织单元 ID 列表。
     * <p>优先读取 {@code unitIds} 数组（新格式），回退读取 {@code unitId} 单值（旧格式兼容）。</p>
     */
    @SuppressWarnings("unchecked")
    private List<Long> extractUnitIds(Map<String, Object> anchorParams) {
        if (anchorParams == null) return Collections.emptyList();

        // 新格式：unitIds 数组
        Object unitIdsObj = anchorParams.get("unitIds");
        if (unitIdsObj instanceof List<?> unitIdsList && !unitIdsList.isEmpty()) {
            List<Long> ids = new ArrayList<>();
            for (Object id : unitIdsList) {
                ids.add(Long.valueOf(id.toString()));
            }
            return ids;
        }

        // 旧格式兼容：unitId 单值
        Object unitIdObj = anchorParams.get("unitId");
        if (unitIdObj != null) {
            return List.of(Long.valueOf(unitIdObj.toString()));
        }

        return Collections.emptyList();
    }

    /**
     * 在指定的多个组织单元中查询拥有指定角色的候选人（预览用）。
     */
    private List<ResolvePreviewResult.CandidateUser> resolveCandidatesForAbsoluteUnits(
            String roleCode, List<Long> unitIds, Long tenantId) {
        if (unitIds == null || unitIds.isEmpty()) {
            return Collections.emptyList();
        }
        return resolveCandidates(roleCode, "ABSOLUTE_UNIT", null, unitIds, tenantId);
    }
}
