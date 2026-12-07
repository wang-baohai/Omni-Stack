package com.omni.hr.security;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.persistence.DataScopeTablePolicy;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * HR 员工、雇佣、考勤、休假及工资批次数据权限 SQL 处理器。
 *
 * <p>员工主表 {@code hr_employee} 与按员工关联的子表（{@code hr_employment}、{@code hr_attendance}、
 * {@code hr_leave_request}、{@code hr_leave_balance}）在非全量范围下按本人账号映射、直属主管及部门范围过滤；
 * 工资批次类表仅允许具备 {@code ALL}/{@code TENANT} 范围的受权上下文访问，缺上下文时统一失败关闭。</p>
 *
 * @author Omni-Stack Team
 */
@Component
public class HrDataPermissionHandler implements MultiDataPermissionHandler, DataScopeTablePolicy {

    private static final String EMPLOYEE_TABLE = "hr_employee";
    private static final Set<String> EMPLOYEE_CHILD_TABLES = Set.of(
            "hr_employment", "hr_attendance", "hr_leave_request", "hr_leave_balance");
    private static final Set<String> TENANT_ADMIN_TABLES = Set.of(
            "hr_payroll_batch", "hr_payroll_handoff", "hr_payroll_input_batch");

    /** {@inheritDoc} */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (table == null || table.getName() == null) {
            return null;
        }
        String tableName = table.getName().toLowerCase(Locale.ROOT);
        boolean isEmployee = EMPLOYEE_TABLE.equals(tableName);
        boolean isEmployeeChild = EMPLOYEE_CHILD_TABLES.contains(tableName);
        boolean isAdminTable = TENANT_ADMIN_TABLES.contains(tableName);
        if (!isEmployee && !isEmployeeChild && !isAdminTable) {
            return null;
        }
        String alias = table.getAlias() == null ? table.getName() : table.getAlias().getName();
        ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
        if (scope == null || scope.effectiveScope() == null || scope.permissionCode() == null
                || scope.tenantId() == null) {
            return deny(alias);
        }
        if ("ALL".equals(scope.effectiveScope()) || "TENANT".equals(scope.effectiveScope())) {
            return null;
        }
        if (isAdminTable) {
            return deny(alias);
        }
        String employeeIdExpr = isEmployee ? alias + ".id" : alias + ".employee_id";
        return parse(employeeScopeCondition(alias, employeeIdExpr, scope), "无法构建 HR 数据权限条件");
    }

    private String employeeScopeCondition(String alias, String employeeIdExpr,
                                          ServiceDataScopeContext.ScopeInfo scope) {
        if (scope.userId() == null) {
            return alias + ".id = -1";
        }
        String selfExists = "EXISTS (SELECT 1 FROM hr_account_mapping hr_am"
                + " WHERE hr_am.employee_id = " + employeeIdExpr
                + " AND hr_am.tenant_id = " + scope.tenantId()
                + " AND hr_am.user_id = " + scope.userId()
                + " AND hr_am.status = 'ACTIVE'"
                + " AND hr_am.deleted = 0)";
        String directReportExists = "EXISTS (SELECT 1 FROM hr_employment hr_mgr"
                + " WHERE hr_mgr.employee_id = " + employeeIdExpr
                + " AND hr_mgr.tenant_id = " + scope.tenantId()
                + " AND hr_mgr.manager_user_id = " + scope.userId()
                + " AND hr_mgr.deleted = 0)";
        String selfOrReport = selfExists + " OR " + directReportExists;
        return switch (scope.effectiveScope()) {
            case "SELF" -> "(" + selfOrReport + ")";
            case "DEPT" -> {
                if (scope.primaryUnitId() == null) {
                    yield "(" + selfOrReport + ")";
                }
                String deptExists = "EXISTS (SELECT 1 FROM hr_employment hr_dept"
                        + " WHERE hr_dept.employee_id = " + employeeIdExpr
                        + " AND hr_dept.tenant_id = " + scope.tenantId()
                        + " AND hr_dept.department_id = " + scope.primaryUnitId()
                        + " AND hr_dept.deleted = 0)";
                yield "(" + selfOrReport + " OR " + deptExists + ")";
            }
            case "DEPT_AND_BELOW", "CUSTOM" -> {
                Set<Long> units = scope.accessibleUnitIds();
                if (units == null || units.isEmpty()) {
                    yield alias + ".id = -1";
                }
                String inClause = units.stream().sorted().map(String::valueOf)
                        .collect(Collectors.joining(", "));
                String unitsExists = "EXISTS (SELECT 1 FROM hr_employment hr_dept"
                        + " WHERE hr_dept.employee_id = " + employeeIdExpr
                        + " AND hr_dept.tenant_id = " + scope.tenantId()
                        + " AND hr_dept.department_id IN (" + inClause + ")"
                        + " AND hr_dept.deleted = 0)";
                yield "(" + selfOrReport + " OR " + unitsExists + ")";
            }
            default -> alias + ".id = -1";
        };
    }

    private Expression parse(String condition, String errorMessage) {
        try {
            return CCJSqlParserUtil.parseCondExpression(condition);
        } catch (Exception exception) {
            throw new IllegalStateException(errorMessage, exception);
        }
    }

    private Expression deny(String alias) {
        return new EqualsTo(new Column(alias + ".id"), new LongValue(-1));
    }
}
