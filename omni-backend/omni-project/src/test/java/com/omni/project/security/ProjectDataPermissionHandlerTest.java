package com.omni.project.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 项目聚合根和子资源数据权限处理器测试。 */
class ProjectDataPermissionHandlerTest {

    private final ProjectDataPermissionHandler handler = new ProjectDataPermissionHandler();

    /** 每次测试后清理数据范围。 */
    @AfterEach
    void clearScope() {
        ServiceDataScopeContext.clear();
    }

    /** 缺少上下文时项目根必须失败关闭。 */
    @Test
    void shouldFailClosedWithoutScope() {
        Expression expression = handler.getSqlSegment(new Table("prj_project"), null, "mapper.select");

        assertThat(expression.toString()).contains("prj_project.id = -1");
    }

    /** ALL 和 TENANT 范围不追加用户条件。 */
    @Test
    void shouldAllowAllAndTenantScopes() {
        ServiceDataScopeContext.set(scope("project:read", "ALL", Set.of()));
        assertThat(handler.getSqlSegment(new Table("prj_project"), null, "mapper.select")).isNull();
        assertThat(handler.getSqlSegment(new Table("prj_timesheet"), null, "mapper.select")).isNull();

        ServiceDataScopeContext.set(scope("project:read", "TENANT", Set.of()));
        assertThat(handler.getSqlSegment(new Table("prj_project"), null, "mapper.select")).isNull();
    }

    /** SELF 范围允许项目负责人或同租户项目成员。 */
    @Test
    void shouldFilterSelfByOwnerOrMembership() {
        ServiceDataScopeContext.set(scope("project:read", "SELF", Set.of()));

        Expression expression = handler.getSqlSegment(new Table("prj_project"), null, "mapper.select");

        assertThat(expression.toString())
                .contains("prj_project.owner_user_id = 12")
                .contains("prj_project_member")
                .contains("prj_pm.user_id = 12")
                .contains("prj_pm.tenant_id = 3");
    }

    /** DEPT_AND_BELOW 范围包含组织过滤和成员可见性。 */
    @Test
    void shouldIncludeUnitsAndMembershipForDeptAndBelow() {
        ServiceDataScopeContext.set(scope("project:read", "DEPT_AND_BELOW", Set.of(8L, 9L)));

        Expression expression = handler.getSqlSegment(new Table("prj_project"), null, "mapper.select");

        assertThat(expression.toString())
                .contains("owner_unit_id IN (8, 9)")
                .contains("owner_user_id = 12")
                .contains("prj_project_member");
    }

    /** 子表通过 prj_project 继承数据权限。 */
    @Test
    void shouldInheritProjectScopeForChildTables() {
        ServiceDataScopeContext.set(scope("project:read", "SELF", Set.of()));

        for (String table : Set.of("prj_task", "prj_budget_baseline", "prj_timesheet", "prj_rate_snapshot")) {
            Expression expression = handler.getSqlSegment(new Table(table), null, "mapper.select");
            assertThat(expression.toString())
                    .contains("prj_project prj_scope_parent")
                    .contains(table + ".project_id")
                    .contains("prj_scope_parent.owner_user_id = 12");
        }
    }

    /** CUSTOM 空组织集合必须失败关闭。 */
    @Test
    void shouldFailClosedForEmptyCustomScope() {
        ServiceDataScopeContext.set(scope("project:read", "CUSTOM", Set.of()));

        assertThat(handler.getSqlSegment(new Table("prj_project"), null, "mapper.select").toString())
                .contains("prj_project.id = -1");
        assertThat(handler.getSqlSegment(new Table("prj_task"), null, "mapper.select").toString())
                .contains("prj_task.id = -1");
    }

    /** 成员表与基础设施表不附加数据权限条件。 */
    @Test
    void shouldIgnoreMemberAndInfrastructureTables() {
        assertThat(handler.getSqlSegment(new Table("prj_project_member"), null, "mapper.select")).isNull();
        assertThat(handler.getSqlSegment(new Table("sys_mq_message"), null, "mapper.select")).isNull();
    }

    private InternalDataScopeDTO scope(String permission, String effectiveScope, Set<Long> units) {
        InternalDataScopeDTO dto = new InternalDataScopeDTO();
        dto.setUserId(12L);
        dto.setTenantId(3L);
        dto.setPermissionCode(permission);
        dto.setPrimaryUnitId(8L);
        dto.setEffectiveScope(effectiveScope);
        dto.setAccessibleUnitIds(units);
        dto.setSecurityVersion(1L);
        return dto;
    }
}
