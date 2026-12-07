package com.omni.project.security;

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
 * 项目聚合根及其子资源数据权限 SQL 处理器。
 *
 * <p>主表 {@code prj_project} 按负责人、所属组织及成员关系过滤；子表通过 {@code project_id}
 * 继承项目根可见性。成员表 {@code prj_project_member} 由租户拦截器保护，避免子查询自递归。</p>
 *
 * @author Omni-Stack Team
 */
@Component
public class ProjectDataPermissionHandler implements MultiDataPermissionHandler, DataScopeTablePolicy {

    private static final String ROOT_TABLE = "prj_project";
    private static final Set<String> CHILD_TABLES = Set.of(
            "prj_task", "prj_budget_baseline", "prj_timesheet", "prj_rate_snapshot");

    /** {@inheritDoc} */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (table == null || table.getName() == null) {
            return null;
        }
        String tableName = table.getName().toLowerCase(Locale.ROOT);
        boolean isRoot = ROOT_TABLE.equals(tableName);
        boolean isChild = CHILD_TABLES.contains(tableName);
        if (!isRoot && !isChild) {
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
        if (isRoot) {
            return parse(rootCondition(alias, scope), "无法构建项目根数据权限条件");
        }
        return parse(childCondition(alias, scope), "无法构建项目子资源数据权限条件");
    }

    private String rootCondition(String alias, ServiceDataScopeContext.ScopeInfo scope) {
        if (scope.userId() == null) {
            return alias + ".id = -1";
        }
        String selfAndMember = alias + ".owner_user_id = " + scope.userId()
                + " OR EXISTS (SELECT 1 FROM prj_project_member prj_pm"
                + " WHERE prj_pm.project_id = " + alias + ".id"
                + " AND prj_pm.tenant_id = " + scope.tenantId()
                + " AND prj_pm.user_id = " + scope.userId()
                + " AND prj_pm.deleted = 0)";
        return switch (scope.effectiveScope()) {
            case "SELF" -> "(" + selfAndMember + ")";
            case "DEPT" -> {
                if (scope.primaryUnitId() == null) {
                    yield "(" + selfAndMember + ")";
                }
                yield "(" + alias + ".owner_unit_id = " + scope.primaryUnitId() + " OR " + selfAndMember + ")";
            }
            case "DEPT_AND_BELOW", "CUSTOM" -> {
                Set<Long> units = scope.accessibleUnitIds();
                if (units == null || units.isEmpty()) {
                    yield alias + ".id = -1";
                }
                String inClause = units.stream().sorted().map(String::valueOf)
                        .collect(Collectors.joining(", "));
                yield "(" + alias + ".owner_unit_id IN (" + inClause + ") OR " + selfAndMember + ")";
            }
            default -> alias + ".id = -1";
        };
    }

    private String childCondition(String alias, ServiceDataScopeContext.ScopeInfo scope) {
        String parentAlias = "prj_scope_parent";
        String parentPredicate = rootCondition(parentAlias, scope);
        if ((parentAlias + ".id = -1").equals(parentPredicate)) {
            return alias + ".id = -1";
        }
        return "EXISTS (SELECT 1 FROM " + ROOT_TABLE + " " + parentAlias
                + " WHERE " + parentAlias + ".id = " + alias + ".project_id"
                + " AND " + parentAlias + ".tenant_id = " + scope.tenantId()
                + " AND " + parentAlias + ".deleted = 0"
                + " AND " + parentPredicate + ")";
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
