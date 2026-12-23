package com.omni.finance.security;

import com.omni.common.core.internal.InternalDataScopeDTO;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 财务系统范围切换与参数维护授权回归测试。
 */
class FinanceSystemScopeTest {

    /** 清理线程上下文。 */
    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
        ServiceDataScopeContext.clear();
        FinanceLegalEntityScopeContext.clear();
    }

    /** 内部折算取数切到系统全量范围，异常后仍恢复原身份、范围和法人集合。 */
    @Test
    void shouldRestoreRestrictedSnapshotAfterFailure() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(42L, 7L, "restricted-user"));
        ServiceDataScopeContext.ScopeInfo scope = new ServiceDataScopeContext.ScopeInfo(
                42L, 7L, "finance:partner-fx:list", 100L, "DEPT", Set.of(100L), 3L);
        ServiceDataScopeContext.set(scope);
        FinanceLegalEntityScopeContext.set(Set.of("LE-SH"));

        assertThatThrownBy(() -> FinanceSystemScope.runAsSystem(7L, "partner-fx-rate-resolver", () -> {
            assertThat(ServiceIdentityContext.require()).isEqualTo(new ServiceRequestIdentity(0L, 7L, "partner-fx-rate-resolver"));
            assertThat(ServiceDataScopeContext.require().effectiveScope()).isEqualTo("ALL");
            assertThat(ServiceDataScopeContext.require().permissionCode()).isEqualTo("SYSTEM");
            assertThat(FinanceLegalEntityScopeContext.get()).isNull();
            throw new IllegalStateException("模拟内部取数失败");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(ServiceIdentityContext.require().userId()).isEqualTo(42L);
        assertThat(ServiceDataScopeContext.get()).isEqualTo(scope);
        assertThat(FinanceLegalEntityScopeContext.get()).containsExactly("LE-SH");
    }

    /** 原本没有上下文时，系统范围退出后不得残留任何 ThreadLocal。 */
    @Test
    void shouldClearAllContextsWhenNoPreviousSnapshot() {
        String result = FinanceSystemScope.runAsSystem(7L, "test", () -> {
            ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
            assertThat(scope).isNotNull();
            return scope.effectiveScope() + ":" + ServiceIdentityContext.requireTenantId();
        });
        assertThat(result).isEqualTo("ALL:7");

        assertThat(ServiceDataScopeContext.get()).isNull();
        assertThat(FinanceLegalEntityScopeContext.get()).isNull();
        assertThatThrownBy(ServiceIdentityContext::require).hasMessageContaining("身份");
    }
}
