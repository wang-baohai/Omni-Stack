package com.omni.booking.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link BookingTenantTablePolicy} 单元测试。
 *
 * @author Omni-Stack Team
 */
class BookingTenantTablePolicyTest {

    private final BookingTenantTablePolicy policy = new BookingTenantTablePolicy();

    @Test
    void should_apply_only_to_bkg_tables_and_skip_outbox() {
        assertThat(policy.appliesTo("bkg_reservation")).isTrue();
        assertThat(policy.appliesTo("BKG_SEGMENT")).isTrue();
        assertThat(policy.appliesTo("sys_mq_message")).isFalse();
        assertThat(policy.appliesTo("prc_rate_tariff")).isFalse();
        assertThat(policy.appliesTo(null)).isFalse();
    }
}
