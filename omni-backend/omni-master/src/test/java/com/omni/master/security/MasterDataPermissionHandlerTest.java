package com.omni.master.security;

import com.omni.common.service.datascope.ServiceDataScopeContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 主数据行级与法人数据权限处理器单元测试。
 *
 * @author Omni-Stack Team
 */
class MasterDataPermissionHandlerTest {

    private final MasterDataPermissionHandler handler = new MasterDataPermissionHandler();

    @AfterEach
    void clear() {
        ServiceDataScopeContext.clear();
        MasterLegalEntityScopeContext.clear();
    }

    @Test
    void shouldFailClosedWhenScopeMissing() {
        Expression expr = handler.getSqlSegment(new Table("md_partner_legal_entity"), null, "selectList");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).contains(".id = -1");
    }

    @Test
    void shouldReturnNullForAllOrTenantScope() {
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                1L, 1L, "master:partner:list", null, "ALL", Set.of(), 1L));
        assertThat(handler.getSqlSegment(new Table("md_partner_legal_entity"), null, "selectList")).isNull();
        assertThat(handler.getSqlSegment(new Table("md_partner_change_request"), null, "selectList")).isNull();
    }

    @Test
    void shouldCombineOwnerAndLegalEntityForDeptScope() {
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                10L, 1L, "master:partner:list", 200L, "DEPT", Set.of(200L), 1L));
        MasterLegalEntityScopeContext.set(new MasterLegalEntityScopeContext.ScopeSnapshot(
                Set.of(1L, 2L), Set.of("LE-01", "LE-02")));

        Expression expr = handler.getSqlSegment(new Table("md_partner_legal_entity"), null, "selectList");

        assertThat(expr).isNotNull();
        String sql = expr.toString();
        assertThat(sql).contains("owner_unit_id = 200");
        assertThat(sql).contains("legal_entity_id IN (1, 2)");
    }

    @Test
    void shouldFilterChangeRequestBySubmitterForSelfScope() {
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                15L, 1L, "master:partner:change:list", 200L, "SELF", Set.of(), 1L));

        Expression expr = handler.getSqlSegment(new Table("md_partner_change_request"), null, "selectList");

        assertThat(expr).isNotNull();
        assertThat(expr.toString()).contains("submitted_user_id = 15");
    }
}
