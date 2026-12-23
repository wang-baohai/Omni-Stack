package com.omni.master.service.support;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客商字段级 Diff 计算单元测试。
 */
class PartnerFieldDiffCalculatorTest {

    /** 仅比较 after 中显式提供的字段并输出结构化差异。 */
    @Test
    void shouldComputeStructuredDiffForProvidedFields() {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("partnerName", "Alpha");
        before.put("creditCode", "91110000MA01ABCX");
        before.put("shortName", "A");
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("partnerName", "Beta");
        after.put("creditCode", "91110000MA01ABCX");
        after.put("shortName", null);

        var diffs = PartnerFieldDiffCalculator.diff(before, after);

        assertThat(diffs).hasSize(1);
        assertThat(diffs.get(0).field()).isEqualTo("partnerName");
        assertThat(diffs.get(0).oldValue()).isEqualTo("Alpha");
        assertThat(diffs.get(0).newValue()).isEqualTo("Beta");
        assertThat(PartnerFieldDiffCalculator.changedFields(diffs)).containsExactly("partnerName");
    }

    /** 无变化时返回空集合。 */
    @Test
    void shouldReturnEmptyWhenNothingChanges() {
        Map<String, Object> before = Map.of("partnerName", "Alpha");
        Map<String, Object> after = Map.of("partnerName", "Alpha");

        assertThat(PartnerFieldDiffCalculator.diff(before, after)).isEmpty();
        assertThat(PartnerFieldDiffCalculator.changedFields(null)).isEmpty();
    }
}
