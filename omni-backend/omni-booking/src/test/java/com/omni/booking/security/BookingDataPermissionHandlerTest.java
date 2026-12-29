package com.omni.booking.security;

import com.omni.common.service.datascope.ServiceDataScopeContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link BookingDataPermissionHandler} 单元测试。
 *
 * @author Omni-Stack Team
 */
class BookingDataPermissionHandlerTest {

    private final BookingDataPermissionHandler handler = new BookingDataPermissionHandler();

    @AfterEach
    void tearDown() {
        ServiceDataScopeContext.clear();
    }

    @Test
    void should_ignore_shared_tables() {
        Table table = new Table("bkg_flight_quota");
        assertThat(handler.getSqlSegment(table, null, "test")).isNull();
    }

    @Test
    void should_deny_when_scope_missing() {
        Table table = new Table("bkg_reservation");
        Expression expr = handler.getSqlSegment(table, null, "test");
        assertThat(expr).isNotNull();
        assertThat(expr.toString()).contains("-1");
    }

    @Test
    void should_allow_all_and_tenant_scope_without_extra_filter() {
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                10L, 1L, "booking:reservation:list", 100L, "TENANT", Set.of(100L), 1L));
        assertThat(handler.getSqlSegment(new Table("bkg_reservation"), null, "test")).isNull();
        assertThat(handler.getSqlSegment(new Table("bkg_segment"), null, "test")).isNull();
    }

    @Test
    void should_filter_root_and_inherit_child_for_self_and_dept_scopes() {
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                10L, 1L, "booking:reservation:list", 100L, "SELF", Set.of(100L), 1L));
        Expression rootSelf = handler.getSqlSegment(new Table("bkg_reservation"), null, "test");
        assertThat(rootSelf.toString()).isEqualTo("bkg_reservation.owner_user_id = 10");

        Expression childSelf = handler.getSqlSegment(new Table("bkg_segment"), null, "test");
        assertThat(childSelf.toString())
                .contains("EXISTS (SELECT 1 FROM bkg_reservation bkg_scope_root")
                .contains("bkg_scope_root.id = bkg_segment.res_id")
                .contains("bkg_scope_root.tenant_id = 1")
                .contains("bkg_scope_root.owner_user_id = 10");

        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                10L, 1L, "booking:reservation:list", 100L, "DEPT_AND_BELOW", Set.of(100L, 101L), 1L));
        Expression rootDept = handler.getSqlSegment(new Table("bkg_reservation"), null, "test");
        assertThat(rootDept.toString()).isEqualTo("bkg_reservation.owner_unit_id IN (100, 101)");
    }
}
