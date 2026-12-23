package com.omni.master.security;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.persistence.DataScopeTablePolicy;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.IsNullExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * 主数据行级数据权限处理器。
 *
 * @author Omni-Stack Team
 */
@Component
public class MasterDataPermissionHandler implements MultiDataPermissionHandler, DataScopeTablePolicy {

    /** {@inheritDoc} */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (table == null || table.getName() == null) {
            return null;
        }
        String tableName = table.getName().replace("`", "").toLowerCase(Locale.ROOT);
        if (!"md_partner_legal_entity".equals(tableName) && !"md_partner_change_request".equals(tableName)) {
            return null;
        }
        String alias = table.getAlias() == null ? table.getName() : table.getAlias().getName();
        ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
        if (scope == null || scope.effectiveScope() == null) {
            return deny(alias);
        }
        if ("ALL".equals(scope.effectiveScope()) || "TENANT".equals(scope.effectiveScope())) {
            return null;
        }

        if ("md_partner_legal_entity".equals(tableName)) {
            return handleLegalEntityScope(alias, scope);
        } else {
            return handleChangeRequestScope(alias, scope);
        }
    }

    private Expression handleLegalEntityScope(String alias, ServiceDataScopeContext.ScopeInfo scope) {
        Expression ownerExpr = null;
        switch (scope.effectiveScope()) {
            case "SELF":
                ownerExpr = equalsLong(alias, "owner_user_id", scope.userId());
                break;
            case "DEPT":
                Expression deptExpr = equalsLong(alias, "owner_unit_id", scope.primaryUnitId());
                Expression nullExprDept = new AndExpression(
                        isNull(alias, "owner_unit_id"),
                        isNull(alias, "owner_user_id"));
                ownerExpr = new OrExpression(deptExpr, new ParenthesedExpressionList<>(nullExprDept));
                break;
            case "DEPT_AND_BELOW":
            case "CUSTOM":
                Expression deptAndBelowExpr = inLongs(alias, "owner_unit_id", scope.accessibleUnitIds());
                Expression nullExprCustom = new AndExpression(
                        isNull(alias, "owner_unit_id"),
                        isNull(alias, "owner_user_id"));
                ownerExpr = new OrExpression(deptAndBelowExpr, new ParenthesedExpressionList<>(nullExprCustom));
                break;
            default:
                return deny(alias);
        }

        MasterLegalEntityScopeContext.ScopeSnapshot entityScope = MasterLegalEntityScopeContext.get();
        if (entityScope != null) {
            if (entityScope.accessibleEntityIds() == null || entityScope.accessibleEntityIds().isEmpty()) {
                return deny(alias);
            }
            Expression entityExpr = inLongs(alias, "legal_entity_id", entityScope.accessibleEntityIds());
            return new AndExpression(new ParenthesedExpressionList<>(ownerExpr), new ParenthesedExpressionList<>(entityExpr));
        }

        return new ParenthesedExpressionList<>(ownerExpr);
    }

    private Expression handleChangeRequestScope(String alias, ServiceDataScopeContext.ScopeInfo scope) {
        switch (scope.effectiveScope()) {
            case "SELF":
                return equalsLong(alias, "submitted_user_id", scope.userId());
            case "DEPT":
                return new OrExpression(
                        equalsLong(alias, "submitted_unit_id", scope.primaryUnitId()),
                        equalsLong(alias, "submitted_user_id", scope.userId())
                );
            case "DEPT_AND_BELOW":
            case "CUSTOM":
                return new OrExpression(
                        inLongs(alias, "submitted_unit_id", scope.accessibleUnitIds()),
                        equalsLong(alias, "submitted_user_id", scope.userId())
                );
            default:
                return deny(alias);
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

    private Expression isNull(String alias, String column) {
        IsNullExpression expression = new IsNullExpression();
        expression.setLeftExpression(new Column(alias + "." + column));
        return expression;
    }

    private Expression deny(String alias) {
        return new EqualsTo(new Column(alias + ".id"), new LongValue(-1));
    }
}