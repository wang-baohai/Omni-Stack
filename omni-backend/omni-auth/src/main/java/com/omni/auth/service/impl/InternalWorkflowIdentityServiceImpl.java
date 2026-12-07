package com.omni.auth.service.impl;

import com.omni.auth.service.InternalWorkflowIdentityService;
import com.omni.common.core.internal.InternalCandidateRequest;
import com.omni.common.core.internal.InternalIdentityUserDTO;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalRoleDTO;
import com.omni.common.core.result.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 工作流身份内部查询服务实现。
 * <p>所有 SQL 显式携带租户条件，并保持既有工作流的组织范围与启用规则。</p>
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class InternalWorkflowIdentityServiceImpl implements InternalWorkflowIdentityService {

    /** 用户列表最大返回数量 */
    private static final int MAX_USERS = 100;

    /** 绝对组织数量上限 */
    private static final int MAX_UNITS = 100;

    /** 组织上溯最大深度 */
    private static final int MAX_DEPTH = 20;

    /** 数据访问组件 */
    private final JdbcTemplate jdbcTemplate;

    /** 命名参数数据访问组件 */
    private final NamedParameterJdbcTemplate namedJdbcTemplate;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<InternalIdentityUserDTO> listUsers(Long tenantId, String keyword) {
        validateTenant(tenantId);
        String base = """
                SELECT u.id, u.username, u.nickname, u.primary_unit_id, ou.name AS unit_name
                FROM sys_user u
                LEFT JOIN sys_org_unit ou ON ou.id = u.primary_unit_id AND ou.tenant_id = u.tenant_id
                WHERE u.tenant_id = ? AND u.status = 1
                """;
        if (StringUtils.hasText(keyword)) {
            String like = "%" + keyword.trim() + "%";
            return jdbcTemplate.query(base + " AND (u.username LIKE ? OR u.nickname LIKE ?) "
                    + "ORDER BY u.id ASC LIMIT " + MAX_USERS, userRowMapper(), tenantId, like, like);
        }
        return jdbcTemplate.query(base + " ORDER BY u.id ASC LIMIT " + MAX_USERS,
                userRowMapper(), tenantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<InternalRoleDTO> listRoles(Long tenantId) {
        validateTenant(tenantId);
        return jdbcTemplate.query("""
                SELECT id, tenant_id, role_code, role_name, data_scope
                FROM sys_role
                WHERE tenant_id = ? AND status = 1
                ORDER BY sort ASC, id ASC
                """, (rs, rowNum) -> {
            InternalRoleDTO dto = new InternalRoleDTO();
            dto.setId(rs.getLong("id"));
            dto.setTenantId(rs.getLong("tenant_id"));
            dto.setRoleCode(rs.getString("role_code"));
            dto.setRoleName(rs.getString("role_name"));
            dto.setDataScope(rs.getString("data_scope"));
            return dto;
        }, tenantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<InternalOrgDTO> listOrgTree(Long tenantId) {
        validateTenant(tenantId);
        return jdbcTemplate.query("""
                SELECT id, tenant_id, parent_id, name, type, unit_code, path, status
                FROM sys_org_unit
                WHERE tenant_id = ? AND status = 1
                ORDER BY sort ASC, id ASC
                """, (rs, rowNum) -> toOrgDTO(rs.getLong("id"), rs.getLong("tenant_id"),
                rs.getObject("parent_id") == null ? null : rs.getLong("parent_id"),
                rs.getString("name"), rs.getString("type"), rs.getString("unit_code"),
                rs.getString("path"), rs.getInt("status")), tenantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InternalOrgDTO getPrimaryOrg(Long userId, Long tenantId) {
        validateTenant(tenantId);
        if (userId == null) {
            return null;
        }
        List<InternalOrgDTO> rows = jdbcTemplate.query("""
                SELECT ou.id, ou.tenant_id, ou.parent_id, ou.name, ou.type, ou.unit_code, ou.path, ou.status
                FROM sys_user u
                JOIN sys_org_unit ou ON ou.id = u.primary_unit_id AND ou.tenant_id = u.tenant_id
                WHERE u.id = ? AND u.tenant_id = ? AND u.status = 1
                LIMIT 1
                """, (rs, rowNum) -> toOrgDTO(rs.getLong("id"), rs.getLong("tenant_id"),
                rs.getObject("parent_id") == null ? null : rs.getLong("parent_id"),
                rs.getString("name"), rs.getString("type"), rs.getString("unit_code"),
                rs.getString("path"), rs.getInt("status")), userId, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InternalOrgDTO getParentOrg(Long unitId, Long tenantId) {
        validateTenant(tenantId);
        if (unitId == null) {
            return null;
        }
        List<Long> parentIds = jdbcTemplate.queryForList("""
                SELECT parent_id FROM sys_org_unit WHERE id = ? AND tenant_id = ?
                """, Long.class, unitId, tenantId);
        if (parentIds.isEmpty() || parentIds.get(0) == null) {
            return null;
        }
        return getOrg(parentIds.get(0), tenantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InternalOrgDTO findParentByType(Long unitId, String type, Long tenantId) {
        validateTenant(tenantId);
        if (unitId == null || !StringUtils.hasText(type)) {
            return null;
        }
        Long currentId = unitId;
        for (int depth = 0; currentId != null && depth < MAX_DEPTH; depth++) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT id, parent_id, type, tenant_id, name, unit_code, path, status
                    FROM sys_org_unit WHERE id = ? AND tenant_id = ?
                    """, currentId, tenantId);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.get(0);
            if (type.equals(row.get("type"))) {
                return toOrgDTO(((Number) row.get("id")).longValue(),
                        ((Number) row.get("tenant_id")).longValue(),
                        row.get("parent_id") == null ? null : ((Number) row.get("parent_id")).longValue(),
                        (String) row.get("name"), (String) row.get("type"),
                        (String) row.get("unit_code"), (String) row.get("path"),
                        ((Number) row.get("status")).intValue());
            }
            Object parentId = row.get("parent_id");
            currentId = parentId == null ? null : ((Number) parentId).longValue();
        }
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InternalOrgDTO findChildByCode(Long parentUnitId, String code, Long tenantId) {
        validateTenant(tenantId);
        if (parentUnitId == null || !StringUtils.hasText(code)) {
            return null;
        }
        List<InternalOrgDTO> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, parent_id, name, type, unit_code, path, status
                FROM sys_org_unit
                WHERE parent_id = ? AND unit_code = ? AND tenant_id = ? AND status = 1
                """, (rs, rowNum) -> toOrgDTO(rs.getLong("id"), rs.getLong("tenant_id"),
                rs.getObject("parent_id") == null ? null : rs.getLong("parent_id"),
                rs.getString("name"), rs.getString("type"), rs.getString("unit_code"),
                rs.getString("path"), rs.getInt("status")), parentUnitId, code, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InternalOrgDTO findSiblingByCode(Long unitId, String code, Long tenantId) {
        validateTenant(tenantId);
        if (unitId == null || !StringUtils.hasText(code)) {
            return null;
        }
        InternalOrgDTO current = getOrg(unitId, tenantId);
        if (current == null || current.getParentId() == null) {
            return null;
        }
        return findChildByCode(current.getParentId(), code, tenantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public InternalOrgDTO findDeptByCode(String code, Long tenantId) {
        validateTenant(tenantId);
        if (!StringUtils.hasText(code)) {
            return null;
        }
        List<InternalOrgDTO> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, parent_id, name, type, unit_code, path, status
                FROM sys_org_unit
                WHERE unit_code = ? AND tenant_id = ? AND status = 1
                LIMIT 1
                """, (rs, rowNum) -> toOrgDTO(rs.getLong("id"), rs.getLong("tenant_id"),
                rs.getObject("parent_id") == null ? null : rs.getLong("parent_id"),
                rs.getString("name"), rs.getString("type"), rs.getString("unit_code"),
                rs.getString("path"), rs.getInt("status")), code, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<Long> listSubtreeIds(Long unitId, Long tenantId) {
        validateTenant(tenantId);
        if (unitId == null) {
            return List.of();
        }
        List<String> paths = jdbcTemplate.queryForList("""
                SELECT path FROM sys_org_unit WHERE id = ? AND tenant_id = ?
                """, String.class, unitId, tenantId);
        if (paths.isEmpty() || paths.get(0) == null) {
            return List.of();
        }
        return jdbcTemplate.queryForList("""
                SELECT id FROM sys_org_unit
                WHERE tenant_id = ? AND (id = ? OR path LIKE ?)
                """, Long.class, tenantId, unitId, paths.get(0) + "%");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public boolean roleExists(Long tenantId, String roleCode) {
        validateTenant(tenantId);
        if (!StringUtils.hasText(roleCode)) {
            return false;
        }
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM sys_role WHERE tenant_id = ? AND role_code = ? AND status = 1
                """, Integer.class, tenantId, roleCode);
        return count != null && count > 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<String> listUserRoleCodes(Long userId, Long tenantId) {
        validateTenant(tenantId);
        if (userId == null) {
            return List.of();
        }
        return jdbcTemplate.queryForList("""
                SELECT r.role_code
                FROM sys_user_role ur
                JOIN sys_role r ON ur.role_id = r.id
                WHERE ur.user_id = ? AND r.tenant_id = ? AND r.status = 1
                ORDER BY r.sort ASC, r.id ASC
                """, String.class, userId, tenantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<InternalIdentityUserDTO> resolveCandidates(InternalCandidateRequest request) {
        if (request == null) {
            throw new BusinessException(400, "候选人请求不能为空");
        }
        validateTenant(request.getTenantId());
        if (!StringUtils.hasText(request.getRoleCode())) {
            throw new BusinessException(400, "角色编码不能为空");
        }
        String mode = StringUtils.hasText(request.getScopeMode()) ? request.getScopeMode() : "SAME_UNIT";
        List<Long> unitIds = switch (mode) {
            case "SAME_UNIT" -> request.getUnitId() == null ? List.of() : List.of(request.getUnitId());
            case "UNIT_AND_BELOW" -> request.getUnitId() == null
                    ? List.of() : listSubtreeIds(request.getUnitId(), request.getTenantId());
            case "CHILDREN_ONLY" -> listChildIds(request.getUnitId(), request.getTenantId());
            case "ABSOLUTE_UNIT" -> normalizeUnits(request.getUnitIds());
            default -> throw new BusinessException(400, "不支持的范围模式: " + mode);
        };
        if (unitIds.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("tenantId", request.getTenantId())
                .addValue("roleCode", request.getRoleCode())
                .addValue("unitIds", unitIds);
        return namedJdbcTemplate.query("""
                SELECT DISTINCT u.id, u.username, u.nickname, u.primary_unit_id, ou.name AS unit_name
                FROM sys_user_role_scope urs
                JOIN sys_role r ON urs.role_id = r.id
                JOIN sys_user u ON urs.user_id = u.id
                LEFT JOIN sys_org_unit ou ON ou.id = u.primary_unit_id AND ou.tenant_id = u.tenant_id
                WHERE r.role_code = :roleCode AND r.tenant_id = :tenantId AND r.status = 1
                  AND urs.unit_id IN (:unitIds) AND urs.status = 1 AND u.status = 1
                ORDER BY u.id ASC
                """, params, userRowMapper());
    }

    private List<Long> listChildIds(Long unitId, Long tenantId) {
        if (unitId == null) {
            return List.of();
        }
        return jdbcTemplate.queryForList("""
                SELECT id FROM sys_org_unit WHERE parent_id = ? AND tenant_id = ? AND status = 1
                """, Long.class, unitId, tenantId);
    }

    private List<Long> normalizeUnits(List<Long> unitIds) {
        if (unitIds == null || unitIds.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : unitIds) {
            if (id != null && unique.size() < MAX_UNITS) {
                unique.add(id);
            }
        }
        return new ArrayList<>(unique);
    }

    private InternalOrgDTO getOrg(Long id, Long tenantId) {
        List<InternalOrgDTO> rows = jdbcTemplate.query("""
                SELECT id, tenant_id, parent_id, name, type, unit_code, path, status
                FROM sys_org_unit WHERE id = ? AND tenant_id = ?
                """, (rs, rowNum) -> toOrgDTO(rs.getLong("id"), rs.getLong("tenant_id"),
                rs.getObject("parent_id") == null ? null : rs.getLong("parent_id"),
                rs.getString("name"), rs.getString("type"), rs.getString("unit_code"),
                rs.getString("path"), rs.getInt("status")), id, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private org.springframework.jdbc.core.RowMapper<InternalIdentityUserDTO> userRowMapper() {
        return (rs, rowNum) -> {
            InternalIdentityUserDTO dto = new InternalIdentityUserDTO();
            dto.setUserId(rs.getLong("id"));
            dto.setUsername(rs.getString("username"));
            dto.setNickname(rs.getString("nickname"));
            dto.setUnitId(rs.getObject("primary_unit_id") == null
                    ? null : rs.getLong("primary_unit_id"));
            dto.setUnitName(rs.getString("unit_name"));
            return dto;
        };
    }

    private InternalOrgDTO toOrgDTO(Long id, Long tenantId, Long parentId, String name,
                                    String type, String unitCode, String path, Integer status) {
        InternalOrgDTO dto = new InternalOrgDTO();
        dto.setId(id);
        dto.setTenantId(tenantId);
        dto.setParentId(parentId);
        dto.setName(name);
        dto.setType(type);
        dto.setUnitCode(unitCode);
        dto.setPath(path);
        dto.setStatus(status);
        return dto;
    }

    private void validateTenant(Long tenantId) {
        if (tenantId == null || tenantId <= 0) {
            throw new BusinessException(400, "租户 ID 无效");
        }
    }
}
