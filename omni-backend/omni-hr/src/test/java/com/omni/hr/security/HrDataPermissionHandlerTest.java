package com.omni.hr.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** HR 员工、考勤休假及工资批次数据权限处理器测试。 */
class HrDataPermissionHandlerTest {

    private final HrDataPermissionHandler handler = new HrDataPermissionHandler();

    /** 每次测试后清理数据范围。 */
    @AfterEach
    void clearScope() {
        ServiceDataScopeContext.clear();
    }

    /** 缺少上下文时员工与工资表必须失败关闭。 */
    @Test
    void shouldFailClosedWithoutScope() {
        assertThat(handler.getSqlSegment(new Table("hr_employee"), null, "mapper.select").toString())
                .contains("hr_employee.id = -1");
        assertThat(handler.getSqlSegment(new Table("hr_payroll_batch"), null, "mapper.select").toString())
                .contains("hr_payroll_batch.id = -1");
    }

    /** ALL 和 TENANT 范围放行员工与工资批次表。 */
    @Test
    void shouldAllowAllAndTenantScopes() {
        ServiceDataScopeContext.set(scope("hr:read", "ALL", Set.of()));
        assertThat(handler.getSqlSegment(new Table("hr_employee"), null, "mapper.select")).isNull();
        assertThat(handler.getSqlSegment(new Table("hr_payroll_batch"), null, "mapper.select")).isNull();

        ServiceDataScopeContext.set(scope("hr:payroll:manage", "TENANT", Set.of()));
        assertThat(handler.getSqlSegment(new Table("hr_payroll_input_batch"), null, "mapper.select")).isNull();
    }

    /** SELF 范围按本人映射或直属主管过滤员工及考勤休假子表。 */
    @Test
    void shouldFilterSelfByAccountMappingOrDirectManager() {
        ServiceDataScopeContext.set(scope("hr:read", "SELF", Set.of()));

        Expression emp = handler.getSqlSegment(new Table("hr_employee"), null, "mapper.select");
        assertThat(emp.toString())
                .contains("hr_account_mapping")
                .contains("hr_am.employee_id = hr_employee.id")
                .contains("hr_am.user_id = 12")
                .contains("hr_mgr.manager_user_id = 12");

        for (String child : Set.of("hr_employment", "hr_attendance", "hr_leave_request", "hr_leave_balance")) {
            Expression childExpr = handler.getSqlSegment(new Table(child), null, "mapper.select");
            assertThat(childExpr.toString())
                    .contains("hr_am.employee_id = " + child + ".employee_id")
                    .contains("hr_mgr.employee_id = " + child + ".employee_id");
        }
    }

    /** 工资批次表在非全量范围下必须失败关闭。 */
    @Test
    void shouldDenyPayrollTablesForNonTenantScopes() {
        ServiceDataScopeContext.set(scope("hr:payroll:manage", "SELF", Set.of()));

        for (String table : Set.of("hr_payroll_batch", "hr_payroll_handoff", "hr_payroll_input_batch")) {
            assertThat(handler.getSqlSegment(new Table(table), null, "mapper.select").toString())
                    .contains(table + ".id = -1");
        }
    }

    /** DEPT_AND_BELOW 范围包含组织集合过滤，空 CUSTOM 失败关闭。 */
    @Test
    void shouldHandleDepartmentScopesAndEmptyCustom() {
        ServiceDataScopeContext.set(scope("hr:read", "DEPT_AND_BELOW", Set.of(8L, 9L)));
        assertThat(handler.getSqlSegment(new Table("hr_employee"), null, "mapper.select").toString())
                .contains("hr_dept.department_id IN (8, 9)");

        ServiceDataScopeContext.set(scope("hr:read", "CUSTOM", Set.of()));
        assertThat(handler.getSqlSegment(new Table("hr_employee"), null, "mapper.select").toString())
                .contains("hr_employee.id = -1");
    }

    /** 账号映射表与基础设施表不附加数据权限条件。 */
    @Test
    void shouldIgnoreAccountMappingAndInfrastructureTables() {
        assertThat(handler.getSqlSegment(new Table("hr_account_mapping"), null, "mapper.select")).isNull();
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
