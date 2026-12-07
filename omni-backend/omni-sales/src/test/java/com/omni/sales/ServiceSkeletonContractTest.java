package com.omni.sales;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.omni.sales.security.SalesTenantTablePolicy;
import org.junit.jupiter.api.Test;

/**
 * 生成服务的租户边界契约测试。
 *
 * @author Omni-Stack Team
 */
class ServiceSkeletonContractTest {

    private final SalesTenantTablePolicy policy = new SalesTenantTablePolicy();

    @Test
    void shouldOnlyApplyTenantIsolationToOwnedTables() {
        assertTrue(policy.appliesTo("sal_sample"));
        assertFalse(policy.appliesTo("sys_mq_message"));
        assertFalse(policy.appliesTo(null));
    }
}
