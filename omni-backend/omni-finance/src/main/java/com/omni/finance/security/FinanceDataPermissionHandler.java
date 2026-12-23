package com.omni.finance.security;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.persistence.DataScopeTablePolicy;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 财务信控与参数域表数据权限 SQL 处理器（架构文档 §8.1）。
 * <p>覆盖 {@code fin_credit_pool}、{@code fin_credit_ledger}、{@code fin_credit_limit_request}、
 * {@code fin_credit_reconciliation_log}、{@code fin_partner_settlement_rule} 与
 * {@code fin_partner_fx_rate}；缺失 {@link ServiceDataScopeContext} 时失败关闭。
 * 信控资金池与流水按已授权法人加共享池 {@code *} 过滤；客商汇率仅按已授权法人过滤；
 * 账期规则按已授权法人加租户级 {@code PARTNER_DEFAULT} 规则（法人编码为空）过滤，后者仅对受限用户只读，
 * 维护入口由服务层校验目标法人。参数解析器经 {@link FinanceSystemScope} 显式切换系统范围。
 * 由 {@code ServicePersistenceAutoConfiguration} 注册在 {@code PaginationInnerInterceptor} 之前。</p>
 *
 * @author Omni-Stack Team
 */
@Component
public class FinanceDataPermissionHandler implements MultiDataPermissionHandler, DataScopeTablePolicy {

    private static final String SHARED_ENTITY = "*";
    private static final Set<String> ENTITY_SCOPED_TABLES = Set.of(
            "fin_credit_pool",
            "fin_credit_ledger");
    private static final String SETTLEMENT_RULE_TABLE = "fin_partner_settlement_rule";
    private static final String PARTNER_FX_RATE_TABLE = "fin_partner_fx_rate";
    private static final String LIMIT_REQUEST_TABLE = "fin_credit_limit_request";
    private static final String RECON_LOG_TABLE = "fin_credit_reconciliation_log";

    /** {@inheritDoc} */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (table == null || table.getName() == null) {
            return null;
        }
        String tableName = table.getName().replace("`", "").toLowerCase(Locale.ROOT);
        if (!ENTITY_SCOPED_TABLES.contains(tableName)
                && !SETTLEMENT_RULE_TABLE.equals(tableName)
                && !PARTNER_FX_RATE_TABLE.equals(tableName)
                && !LIMIT_REQUEST_TABLE.equals(tableName)
                && !RECON_LOG_TABLE.equals(tableName)) {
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
        Set<String> entities = FinanceLegalEntityScopeContext.get();
        if (entities == null || entities.isEmpty()) {
            return deny(alias);
        }
        if (PARTNER_FX_RATE_TABLE.equals(tableName)) {
            Set<String> strictCodes = entities.stream()
                    .filter(code -> code != null && !code.isBlank() && !SHARED_ENTITY.equals(code))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            return strictCodes.isEmpty() ? deny(alias) : inStrings(alias, "legal_entity_code", strictCodes);
        }
        if (SETTLEMENT_RULE_TABLE.equals(tableName)) {
            // 账期规则对受限用户只读开放租户级 PARTNER_DEFAULT（空法人），仅可写已授权法人，见 FinanceLegalEntityScopeContext#permits。
            Set<String> strictCodes = entities.stream()
                    .filter(code -> code != null && !code.isBlank() && !SHARED_ENTITY.equals(code))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            strictCodes.add("");
            return inStrings(alias, "legal_entity_code", strictCodes);
        }
        Set<String> allowedCodes = new LinkedHashSet<>(entities);
        allowedCodes.add(SHARED_ENTITY);

        if (ENTITY_SCOPED_TABLES.contains(tableName)) {
            return inStrings(alias, "legal_entity_code", allowedCodes);
        }
        if (LIMIT_REQUEST_TABLE.equals(tableName)) {
            Expression entityExpr = inStrings(alias, "legal_entity_code", allowedCodes);
            Expression ownerExpr = requesterScope(alias, scope);
            return new AndExpression(entityExpr, new ParenthesedExpressionList<>(ownerExpr));
        }
        return reconInherited(alias, scope, allowedCodes);
    }

    private Expression requesterScope(String alias, ServiceDataScopeContext.ScopeInfo scope) {
        return switch (scope.effectiveScope()) {
            case "SELF" -> equalsLong(alias, "requester_user_id", scope.userId());
            case "DEPT" -> orSelf(equalsLong(alias, "requester_unit_id", scope.primaryUnitId()), alias, scope.userId());
            case "DEPT_AND_BELOW", "CUSTOM" ->
                    orSelf(inLongs(alias, "requester_unit_id", scope.accessibleUnitIds()), alias, scope.userId());
            default -> deny(alias);
        };
    }

    private Expression orSelf(Expression unitExpr, String alias, Long userId) {
        if (userId == null) {
            return unitExpr;
        }
        return new OrExpression(unitExpr, equalsLong(alias, "requester_user_id", userId));
    }

    private Expression reconInherited(String alias, ServiceDataScopeContext.ScopeInfo scope, Set<String> allowedCodes) {
        if (scope.tenantId() == null) {
            return deny(alias);
        }
        String inClause = allowedCodes.stream()
                .sorted()
                .map(code -> "'" + code.replace("'", "''") + "'")
                .collect(Collectors.joining(", "));
        String condition = "EXISTS (SELECT 1 FROM fin_credit_pool fin_scope_pool"
                + " WHERE fin_scope_pool.id = " + alias + ".pool_id"
                + " AND fin_scope_pool.tenant_id = " + scope.tenantId()
                + " AND fin_scope_pool.legal_entity_code IN (" + inClause + "))";
        try {
            return CCJSqlParserUtil.parseCondExpression(condition);
        } catch (Exception exception) {
            throw new IllegalStateException("无法构建信控对账日志数据权限条件", exception);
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

    private Expression inStrings(String alias, String column, Set<String> values) {
        ParenthesedExpressionList<Expression> list = new ParenthesedExpressionList<>();
        values.stream().sorted().forEach(value -> list.add(new StringValue(value)));
        InExpression expression = new InExpression();
        expression.setLeftExpression(new Column(alias + "." + column));
        expression.setRightExpression(list);
        return expression;
    }

    private Expression deny(String alias) {
        return new EqualsTo(new Column(alias + ".id"), new LongValue(-1));
    }
}
