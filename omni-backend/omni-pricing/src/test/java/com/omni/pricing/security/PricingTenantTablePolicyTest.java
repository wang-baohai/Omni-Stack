package com.omni.pricing.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PricingTenantTablePolicy} 单元测试（覆盖全部基线及 WP-P02 新增运价主数据表）。
 *
 * @author Omni-Stack Team
 */
class PricingTenantTablePolicyTest {

    private final PricingTenantTablePolicy policy = new PricingTenantTablePolicy();

    @Test
    void should_apply_only_to_prc_tables_and_skip_outbox() {
        List<String> prcTables = List.of(
                "prc_product", "prc_sales_policy", "prc_rate_tariff", "prc_agreement_quota",
                "prc_awb_stock_range", "prc_flight_cost", "prc_event_inbox",
                "prc_group", "prc_group_member", "prc_weight_level", "prc_weight_level_item",
                "prc_weight_level_scale", "prc_uld_base_weight", "prc_uld_base_weight_log",
                "prc_area_precision", "prc_line_min_weight", "prc_agent_min_charge",
                "prc_fx_rate", "prc_serial_config",
                "prc_rate_template_l1", "prc_rate_template_l2", "prc_agreement", "prc_agreement_item",
                "prc_agreement_item_price", "prc_agreement_date_range", "prc_agreement_base_price",
                "prc_agreement_delete", "prc_rate_published_group", "prc_rate_published",
                "prc_rate_published_price",
                "prc_tact_rate", "prc_special_cargo_rate", "prc_extra_charge_rate",
                "prc_rule_tact_extra", "prc_awb_adjust_rate", "prc_awb_adjust_extra",
                "prc_awb_additional_fee", "prc_adjust_threshold", "prc_guide_rate",
                "prc_guide_gen_config", "prc_rule_match_priority", "prc_rule_bottom_match",
                "prc_rule_linkage", "prc_freight_calc_log", "prc_rate_abnormal",
                "prc_addup_pool", "prc_quota_period_item", "prc_quota_awb_detail",
                "prc_quota_adjust", "prc_quota_relief", "prc_penalty_rule",
                "prc_penalty_record", "PRC_AWB_STOCK_RANGE");
        for (String table : prcTables) {
            assertThat(policy.appliesTo(table)).as("table=%s", table).isTrue();
        }
        assertThat(policy.appliesTo("sys_mq_message")).isFalse();
        assertThat(policy.appliesTo("flt_dynamic_leg")).isFalse();
        assertThat(policy.appliesTo(null)).isFalse();
    }
}
