package com.omni.pricing.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link AddUpUtil}、{@link RateFilterLogger} 与 {@link IncomePreallocationKeeper} 单元测试。
 */
class AddUpAndPreallocationTest {

    @Test
    void addUpUtilShouldUnifyKeysPreserveCoVisiblePoliciesAndUseMaxForSharedUld() {
        assertThat(AddUpUtil.buildAddUpKey("DXLD", "MU587", "AGM1", "AGT001", "PVG", "LAX", "PMC"))
                .isEqualTo("DXLD|AGT001|PVG-LAX");
        assertThat(AddUpUtil.buildAddUpKey("DBLJ", "MU587", "AGM1", "AGT001", "PVG", "LAX", "PMC"))
                .isEqualTo("DBLJ|MU587|AGT001|PMC");

        List<AddUpUtil.BookingLegRef> legs = List.of(
                new AddUpUtil.BookingLegRef("FLT-1", "BLBK", "112-001", "PMC001", new BigDecimal("1800"), 1),
                new AddUpUtil.BookingLegRef("FLT-1", "BLBK", "112-001", "PMC001", new BigDecimal("1800"), 2),
                new AddUpUtil.BookingLegRef("FLT-1", "BLKK", "112-002", "PMC001", new BigDecimal("2100"), 1),
                new AddUpUtil.BookingLegRef("FLT-1", "BLKK", "112-003", null, new BigDecimal("350"), 1)
        );
        // 同航班闭口 BLBK 与开口 BLKK 共存互不过滤
        Map<AddUpUtil.FlightPolicyGroupKey, AddUpUtil.BookingLegRef> grouped = AddUpUtil.groupFirstLegByFlightAndPolicy(legs);
        assertThat(grouped).hasSize(2);
        assertThat(grouped.get(new AddUpUtil.FlightPolicyGroupKey("FLT-1", "BLBK")).legSeq()).isEqualTo(1);
        assertThat(grouped.get(new AddUpUtil.FlightPolicyGroupKey("FLT-1", "BLKK")).awbNo()).isEqualTo("112-002");

        // 共享 ULD PMC001 取 max(1800, 2100) = 2100 + 散货 350 = 2450.000
        assertThat(AddUpUtil.aggregateSharedUldWeight(legs)).isEqualByComparingTo("2450.000");
    }

    @Test
    void filterLoggerShouldMergeForksInOrderAndPreallocationShouldHaveZeroDrift() {
        RateFilterLogger root = new RateFilterLogger();
        root.log("INIT", "START", "begin");
        RateFilterLogger child = root.fork("ZDTH-PER");
        child.log("FORK", "EVAL", "per branch");
        root.log("MAIN", "NEXT", "main step");
        root.merge(child);
        assertThat(root.snapshot()).extracting(RateFilterLogger.TraceEntry::seq).containsExactly(1, 2, 3);

        // 100.00 分摊到 3 个等权目标：33.33, 33.33, 首项吸收尾差 33.34，总和严格 100.00
        Map<String, BigDecimal> alloc = IncomePreallocationKeeper.allocate(
                new BigDecimal("100.00"),
                List.of(
                        new IncomePreallocationKeeper.AllocTarget("AWB-C", BigDecimal.ONE),
                        new IncomePreallocationKeeper.AllocTarget("AWB-A", BigDecimal.ONE),
                        new IncomePreallocationKeeper.AllocTarget("AWB-B", BigDecimal.ONE)),
                2);
        assertThat(alloc.get("AWB-A")).isEqualByComparingTo("33.34");
        assertThat(alloc.get("AWB-B")).isEqualByComparingTo("33.33");
        assertThat(alloc.get("AWB-C")).isEqualByComparingTo("33.33");
        BigDecimal sum = alloc.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo("100.00");
    }
}
