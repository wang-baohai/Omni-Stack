package com.omni.pricing.domain;

import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link TactRateSortUtil} 单元测试：国际 PERIOD 期次锁定、手工 agmId 优先、靠级取优、外航最高价与特货 S/M 回写。
 */
class TactRateSortUtilTest {

    @Test
    void internationalShouldLockLatestPeriodAndPreventCrossPeriodMixing() {
        PrcTactRate oldCheapQ100 = tact(1L, null, "202612", "MU", null, "Q", "100", "22.00", LocalDate.of(2026, 12, 1));
        PrcTactRate newN = tact(2L, null, "202701", "MU", null, "N", "0", "40.00", LocalDate.of(2026, 12, 15));
        PrcTactRate newQ100 = tact(3L, null, "202701", "MU", null, "Q", "100", "30.20", LocalDate.of(2026, 12, 15));

        List<PrcTactRate> filtered = TactRateSortUtil.filterAndSort(List.of(oldCheapQ100, newN, newQ100), "I", false);
        assertThat(filtered).extracting(PrcTactRate::getPeriod).containsOnly("202701");

        PricingSpecialDtos.TactCalcResult res = TactRateSortUtil.evaluateTact(
                List.of(oldCheapQ100, newN, newQ100), "I", "MU", null, null, new BigDecimal("120"), null);
        assertThat(res.matched()).isTrue();
        assertThat(res.period()).isEqualTo("202701");
        assertThat(res.unitPrice()).isEqualByComparingTo("30.2000");
        assertThat(res.actualRateClass()).isEqualTo("Q");
    }

    @Test
    void foreignCarrierBucketShouldSelectHighestPriceOnSameWeightBreak() {
        PrcTactRate sqLow = tact(10L, null, "202701", "SQ", null, "Q", "100", "31.80", LocalDate.of(2026, 12, 15));
        PrcTactRate cxHigh = tact(11L, null, "202701", "CX", null, "Q", "100", "35.40", LocalDate.of(2026, 12, 15));

        PricingSpecialDtos.TactCalcResult res = TactRateSortUtil.evaluateTact(
                List.of(sqLow, cxHigh), "I", "MU", null, null, new BigDecimal("120"), null);
        assertThat(res.matched()).isTrue();
        assertThat(res.sourceBucket()).isEqualTo("TACT_O");
        assertThat(res.carrierCode()).isEqualTo("CX");
        assertThat(res.unitPrice()).isEqualByComparingTo("35.4000");
    }

    @Test
    void breakWeightLookaheadAndSpecialCargoSClassDowngradeToMShouldWork() {
        PrcTactRate m = tact(20L, null, "202701", "MU", null, "M", null, "460.00", LocalDate.of(2026, 12, 15));
        PrcTactRate n = tact(21L, null, "202701", "MU", null, "N", "0", "40.00", LocalDate.of(2026, 12, 15));
        PrcTactRate q45 = tact(22L, null, "202701", "MU", null, "Q", "45", "34.50", LocalDate.of(2026, 12, 15));

        // 42kg: 直接按 N=42*40=1680，靠级 Q45=45*34.5=1552.5 更低
        PricingSpecialDtos.TactCalcResult lookahead = TactRateSortUtil.evaluateTact(
                List.of(m, n, q45), "I", "MU", null, null, new BigDecimal("42"), null);
        assertThat(lookahead.totalCharge()).isEqualByComparingTo("1552.5000");
        assertThat(lookahead.appliedWeightBreak()).contains("靠级");

        // 特货 PER (1.5x): 5kg * 60 = 300 < M(460*1.5=690) -> 降级为 M
        PrcSpecialCargoRate per = new PrcSpecialCargoRate();
        per.setSplCode("PER");
        per.setNMultiplier(new BigDecimal("1.5000"));
        per.setMMultiplier(new BigDecimal("1.5000"));
        per.setMinChargeFloor(new BigDecimal("500.0000"));

        PricingSpecialDtos.TactCalcResult splSmall = TactRateSortUtil.evaluateTact(
                List.of(m, n, q45), "I", "MU", null, null, new BigDecimal("5"), per);
        assertThat(splSmall.actualRateClass()).isEqualTo("M");
        assertThat(splSmall.totalCharge()).isEqualByComparingTo("690.0000");

        // 特货 50kg * 60 = 3000 > 690 -> 保持 S 级
        PricingSpecialDtos.TactCalcResult splLarge = TactRateSortUtil.evaluateTact(
                List.of(m, n, q45), "I", "MU", null, null, new BigDecimal("50"), per);
        assertThat(splLarge.actualRateClass()).isEqualTo("S");
        assertThat(splLarge.totalCharge()).isEqualByComparingTo("3000.0000");
    }

    private PrcTactRate tact(Long id, Long agmId, String period, String carrier, String cargo,
                             String rc, String wb, String price, LocalDate eff) {
        PrcTactRate r = new PrcTactRate();
        r.setId(id);
        r.setAgmId(agmId);
        r.setPeriod(period);
        r.setDi("I");
        r.setOrigin("PVG");
        r.setDest("LAX");
        r.setCarrierCode(carrier);
        r.setCargoCode(cargo);
        r.setRateClass(rc);
        r.setWeightBreak(wb != null ? new BigDecimal(wb) : null);
        r.setUnitPrice(new BigDecimal(price));
        r.setCurrencyCode("CNY");
        r.setEffectiveDate(eff);
        r.setExpireDate(LocalDate.of(2027, 12, 31));
        r.setStatus("ACTIVE");
        return r;
    }
}
