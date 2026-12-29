package com.omni.booking.security;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.persistence.DataScopeTablePolicy;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 订舱聚合根及子表数据权限 SQL 处理器。
 * <p>
 * 规则：
 * <ul>
 *     <li>{@code bkg_reservation}：按 {@code owner_user_id / owner_unit_id} 应用组织/个人范围；</li>
 *     <li>{@code bkg_segment / bkg_change_request / bkg_attachment / bkg_history}：通过 EXISTS 继承根表范围，
 *         不向无 owner 列的子表追加不存在字段；</li>
 *     <li>舱位、预设、规则、CBA、补运、门户映射等租户共享表或门户专用表不附加管理端 owner 条件。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Component
public class BookingDataPermissionHandler implements MultiDataPermissionHandler, DataScopeTablePolicy {

    private static final Set<String> ROOT_TABLES = Set.of("bkg_reservation");

    private static final Map<String, String> CHILD_TABLES = Map.of(
            "bkg_segment", "res_id",
            "bkg_change_request", "res_id",
            "bkg_attachment", "res_id",
            "bkg_history", "res_id");

    /** {@inheritDoc} */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (table == null || table.getName() == null) {
            return null;
        }
        String tableName = table.getName().toLowerCase(Locale.ROOT);
        boolean isRoot = ROOT_TABLES.contains(tableName);
        String fkColumn = CHILD_TABLES.get(tableName);
        if (!isRoot && fkColumn == null) {
            return null;
        }
        String alias = table.getAlias() == null ? table.getName() : table.getAlias().getName();
        ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
        if (scope == null || scope.effectiveScope() == null || scope.permissionCode() == null) {
            return deny(alias);
        }
        if ("ALL".equals(scope.effectiveScope()) || "TENANT".equals(scope.effectiveScope())) {
            return null;
        }
        if (isRoot) {
            return rootCondition(alias, scope);
        }
        return inheritedCondition(alias, fkColumn, scope);
    }

    private Expression rootCondition(String alias, ServiceDataScopeContext.ScopeInfo scope) {
        return switch (scope.effectiveScope()) {
            case "SELF" -> equalsLong(alias, "owner_user_id", scope.userId());
            case "DEPT" -> equalsLong(alias, "owner_unit_id", scope.primaryUnitId());
            case "DEPT_AND_BELOW", "CUSTOM" -> inLongs(alias, "owner_unit_id", scope.accessibleUnitIds());
            default -> deny(alias);
        };
    }

    private Expression inheritedCondition(String alias, String fkColumn,
                                          ServiceDataScopeContext.ScopeInfo scope) {
        if (scope.tenantId() == null) {
            return deny(alias);
        }
        String parentAlias = "bkg_scope_root";
        Expression parentScope = rootCondition(parentAlias, scope);
        String sql = "EXISTS (SELECT 1 FROM bkg_reservation " + parentAlias
                + " WHERE " + parentAlias + ".id = " + alias + "." + fkColumn
                + " AND " + parentAlias + ".tenant_id = " + scope.tenantId()
                + " AND " + parentAlias + ".deleted = 0"
                + " AND " + parentScope + ")";
        try {
            return CCJSqlParserUtil.parseCondExpression(sql);
        } catch (Exception exception) {
            throw new IllegalStateException("无法构建订舱子资源数据权限条件", exception);
        }
    }

    private Expression equalsLong(String alias, String column, Long value) {
        if (value == null) {
            return deny(alias);
        }
        return new EqualsTo(new Column(alias + "." + column), new LongValue(value));
    }

    private Expression inLongs(String alias, String column, Set<Long> values) {
        if (values == null || values.isEmpty()) {
            return deny(alias);
        }
        ParenthesedExpressionList<Expression> list = new ParenthesedExpressionList<>();
        values.stream().sorted().forEach(value -> list.add(new LongValue(value)));
        InExpression expression = new InExpression();
        expression.setLeftExpression(new Column(alias + "." + column));
        expression.setRightExpression(list);
        return expression;
    }

    private Expression deny(String alias) {
        return new EqualsTo(new Column(alias + ".id"), new LongValue(-1));
    }
}
