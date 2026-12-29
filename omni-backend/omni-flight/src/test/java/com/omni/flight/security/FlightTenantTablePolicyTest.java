package com.omni.flight.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link FlightTenantTablePolicy} 单元测试。
 *
 * @author Omni-Stack Team
 */
class FlightTenantTablePolicyTest {

    private final FlightTenantTablePolicy policy = new FlightTenantTablePolicy();

    @Test
    void should_apply_only_to_flt_tables_and_skip_outbox() {
        assertThat(policy.appliesTo("flt_dynamic_leg")).isTrue();
        assertThat(policy.appliesTo("FLT_AIRPORT")).isTrue();
        assertThat(policy.appliesTo("sys_mq_message")).isFalse();
        assertThat(policy.appliesTo("bkg_reservation")).isFalse();
        assertThat(policy.appliesTo(null)).isFalse();
    }
}
