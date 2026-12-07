package com.omni.master;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.omni.master.security.MasterTenantTablePolicy;
import org.junit.jupiter.api.Test;

/**
 * 生成服务的租户边界契约测试。
 *
 * @author Omni-Stack Team
 */
class ServiceSkeletonContractTest {

    private final MasterTenantTablePolicy policy = new MasterTenantTablePolicy();

    @Test
    void shouldOnlyApplyTenantIsolationToOwnedTables() {
        assertTrue(policy.appliesTo("md_sample"));
        assertFalse(policy.appliesTo("sys_mq_message"));
        assertFalse(policy.appliesTo(null));
    }
}
