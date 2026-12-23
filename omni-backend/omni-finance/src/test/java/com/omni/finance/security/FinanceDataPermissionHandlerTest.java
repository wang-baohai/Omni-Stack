package com.omni.finance.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 财务信控域行级/法人级数据权限处理器单元测试（架构文档 §8.1）。
 */
class FinanceDataPermissionHandlerTest {

    private final FinanceDataPermissionHandler handler = new FinanceDataPermissionHandler();

    /** 清理线程上下文。 */
    @AfterEach
    void tearDown() {
        ServiceDataScopeContext.clear();
        FinanceLegalEntityScopeContext.clear();
    }

    /** 非信控域表不受本处理器影响，直接放行。 */
    @Test
    void shouldIgnoreUnrelatedTables() {
        Expression expr = handler.getSqlSegment(new Table("fin_ledger"), null, "selectList");
        assertThat(expr).isNull();
    }

    /** 缺少数据权限上下文时必须失败关闭（id = -1）。 */
    @Test
    void shouldFailClosedWhenScopeMissing() {
        Expression expr = handler.getSqlSegment(new Table("fin_credit_pool"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).isEqualTo("fin_credit_pool.id = -1");
    }

    /** ALL / TENANT 数据范围直接放行全租户。 */
    @Test
    void shouldAllowAllAndTenantScopes() {
        ServiceDataScopeContext.set(scope("ALL", 10L, null, Set.of()));
        assertThat(handler.getSqlSegment(new Table("fin_credit_pool"), null, "selectList")).isNull();

        ServiceDataScopeContext.set(scope("TENANT", 10L, null, Set.of()));
        assertThat(handler.getSqlSegment(new Table("fin_credit_limit_request"), null, "selectList")).isNull();
    }

    /** 受限用户缺少授权法人集合时必须失败关闭。 */
    @Test
    void shouldFailClosedWhenAuthorizedEntitiesEmpty() {
        ServiceDataScopeContext.set(scope("DEPT", 10L, 100L, Set.of(100L)));
        FinanceLegalEntityScopeContext.set(Set.of());

        Expression expr = handler.getSqlSegment(new Table("fin_credit_pool"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).isEqualTo("fin_credit_pool.id = -1");
    }

    /** 受限用户在 fin_credit_pool 上仅可见已授权法人及共享池 '*'。 */
    @Test
    void shouldRestrictCreditPoolByAuthorizedEntitiesPlusShared() {
        ServiceDataScopeContext.set(scope("DEPT", 10L, 100L, Set.of(100L)));
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH", "LE-BJ"));

        Expression expr = handler.getSqlSegment(new Table("fin_credit_pool"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).isEqualTo("fin_credit_pool.legal_entity_code IN ('*', 'LE-BJ', 'LE-SH')");
    }

    /** 受限用户在 fin_credit_limit_request 上必须叠加法人范围与申请人/部门范围。 */
    @Test
    void shouldRestrictLimitRequestByEntityAndRequesterScope() {
        ServiceDataScopeContext.set(scope("SELF", 42L, 100L, Set.of(100L)));
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH"));

        Expression expr = handler.getSqlSegment(new Table("fin_credit_limit_request"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString())
                .contains("fin_credit_limit_request.legal_entity_code IN ('*', 'LE-SH')")
                .contains("fin_credit_limit_request.requester_user_id = 42");
    }

    /** fin_credit_reconciliation_log 通过 EXISTS 子查询继承 fin_credit_pool 法人权限。 */
    @Test
    void shouldRestrictReconciliationLogViaExistsSubquery() {
        ServiceDataScopeContext.set(scope("DEPT_AND_BELOW", 42L, 100L, Set.of(100L, 101L)));
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH"));

        Expression expr = handler.getSqlSegment(new Table("fin_credit_reconciliation_log"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString())
                .contains("EXISTS (SELECT 1 FROM fin_credit_pool fin_scope_pool")
                .contains("fin_credit_reconciliation_log.pool_id").doesNotContain("1 = 1");
    }

    /** 客商汇率与账期规则在缺少上下文或未绑定法人时失败关闭。 */
    @Test
    void shouldFailClosedForParameterTablesWithoutScopeOrEntities() {
        for (String table : new String[]{"fin_partner_fx_rate", "fin_partner_settlement_rule"}) {
            ServiceDataScopeContext.clear();
            FinanceLegalEntityScopeContext.clear();
            assertThat(handler.getSqlSegment(new Table(table), null, "selectList").toString())
                    .isEqualTo(table + ".id = -1");
            ServiceDataScopeContext.set(scope("SELF", 42L, 100L, Set.of(100L)));
            assertThat(handler.getSqlSegment(new Table(table), null, "selectList").toString())
                    .isEqualTo(table + ".id = -1");
        }
    }

    /** 客商汇率仅按已授权法人过滤，不追加共享池通配符或租户级空法人。 */
    @Test
    void shouldRestrictPartnerFxStrictlyByAuthorizedEntities() {
        ServiceDataScopeContext.set(scope("DEPT", 10L, 100L, Set.of(100L)));
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH", "*", " "));

        Expression expr = handler.getSqlSegment(new Table("`fin_partner_fx_rate`").withAlias(new net.sf.jsqlparser.expression.Alias("r", true)), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).isEqualTo("r.legal_entity_code IN ('LE-SH')");
    }

    /** 账期规则对受限用户返回已授权法人与租户级 PARTNER_DEFAULT，但不返回其他法人。 */
    @Test
    void shouldRestrictSettlementRulesToAuthorizedEntitiesAndTenantDefault() {
        ServiceDataScopeContext.set(scope("CUSTOM", 42L, 100L, Set.of(100L)));
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH", "*"));

        Expression expr = handler.getSqlSegment(new Table("fin_partner_settlement_rule"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).isEqualTo("fin_partner_settlement_rule.legal_entity_code IN ('', 'LE-SH')");
    }

    /** 只有通配符或空编码的受限用户不得读取客商汇率，账期规则最多只读租户级默认。 */
    @Test
    void shouldNotTreatWildcardAsParameterEntityGrant() {
        ServiceDataScopeContext.set(scope("DEPT", 10L, 100L, Set.of(100L)));
        FinanceLegalEntityScopeContext.set(Set.of("*", " "));
        assertThat(handler.getSqlSegment(new Table("fin_partner_fx_rate"), null, "selectList").toString())
                .isEqualTo("fin_partner_fx_rate.id = -1");
        assertThat(handler.getSqlSegment(new Table("fin_partner_settlement_rule"), null, "selectList").toString())
                .isEqualTo("fin_partner_settlement_rule.legal_entity_code IN ('')");
    }

    /** 全量或租户范围用户可读全部财务参数行。 */
    @Test
    void shouldAllowTenantScopeForParameterTables() {
        ServiceDataScopeContext.set(scope("TENANT", 10L, null, Set.of()));
        assertThat(handler.getSqlSegment(new Table("fin_partner_fx_rate"), null, "selectList")).isNull();
        assertThat(handler.getSqlSegment(new Table("fin_partner_settlement_rule"), null, "selectList")).isNull();
    }

    /** 参数维护判定：未绑定或已授权法人放行；受限时空编码、通配符和其他法人均拒绝。 */
    @Test
    void permitsShouldRequireExactEntityForRestrictedMaintenance() {
        assertThat(FinanceLegalEntityScopeContext.permits("")).isTrue();
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH"));
        assertThat(FinanceLegalEntityScopeContext.permits("LE-SH")).isTrue();
        assertThat(FinanceLegalEntityScopeContext.permits("LE-BJ")).isFalse();
        assertThat(FinanceLegalEntityScopeContext.permits("")).isFalse();
        assertThat(FinanceLegalEntityScopeContext.permits(null)).isFalse();
        assertThat(FinanceLegalEntityScopeContext.permits("*")).isFalse();
        FinanceLegalEntityScopeContext.set(Set.of());
        assertThat(FinanceLegalEntityScopeContext.permits("LE-SH")).isFalse();
        FinanceLegalEntityScopeContext.clear();
        assertThat(FinanceLegalEntityScopeContext.get()).isNull();
    }

    private InternalDataScopeDTO scope(String effectiveScope, Long userId, Long primaryUnitId, Set<Long> units) {
        InternalDataScopeDTO dto = new InternalDataScopeDTO();
        dto.setTenantId(1L);
        dto.setUserId(userId);
        dto.setPrimaryUnitId(primaryUnitId);
        dto.setAccessibleUnitIds(units);
        dto.setPermissionCode("finance:credit:list");
        dto.setEffectiveScope(effectiveScope);
        return dto;
    }
}
