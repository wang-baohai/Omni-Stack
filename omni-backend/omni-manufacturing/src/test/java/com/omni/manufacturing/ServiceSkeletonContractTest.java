package com.omni.manufacturing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.omni.manufacturing.security.ManufacturingTenantTablePolicy;
import org.junit.jupiter.api.Test;

/**
 * 生成服务的租户边界契约测试。
 *
 * @author Omni-Stack Team
 */
class ServiceSkeletonContractTest {

    private final ManufacturingTenantTablePolicy policy = new ManufacturingTenantTablePolicy();

    @Test
    void shouldOnlyApplyTenantIsolationToOwnedTables() {
        assertTrue(policy.appliesTo("manufacturing_sample"));
        assertFalse(policy.appliesTo("sys_mq_message"));
        assertFalse(policy.appliesTo(null));
    }
}
