package com.omni.pricing.domain;

import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PricingFormulaCalculator} 单元测试：全计价方式公式与 TACT 佣金三条件精确守卫。
 */
class PricingFormulaAndCommissionTest {

    @Test
    void shouldCalculateWeightDensityUldPivotZbljAndCharter() {
        // 1. MDBL 密度比二维矩阵
        PrcRatePublished mdbl = row("MDBL");
        List<PrcRatePublishedPrice> mdblPrices = List.of(
                cell("Q100", "100", "1:167", null, "UNIT", "21.50"),
                cell("Q100", "100", "1:300", null, "UNIT", "19.80"));
        PricingFormulaCalculator.FormulaResult rMdbl = PricingFormulaCalculator.evaluate(
                mdbl, mdblPrices, new BigDecimal("200"), new BigDecimal("200"), "1:300", null, 0);
        assertThat(rMdbl.freightCharge()).isEqualByComparingTo("3960.0000");

        // 2. DBSY 单板基重 2800kg + 超重 200kg * 16.20 = 48500 + 3240 = 51740
        PrcRatePublished dbsy = row("DBSY");
        List<PrcRatePublishedPrice> dbsyPrices = List.of(
                cell("PIVOT", "2800", null, "PMC", "PIVOT", "48500.00"),
                cell("OVER", "2800", null, "PMC", "OVER_PIVOT", "16.20"));
        PricingFormulaCalculator.FormulaResult rDbsy = PricingFormulaCalculator.evaluate(
                dbsy, dbsyPrices, new BigDecimal("3000"), new BigDecimal("3000"), null, "PMC", 1);
        assertThat(rDbsy.freightCharge()).isEqualByComparingTo("51740.0000");

        // 3. ZBLJ 整板累计 3 板 -> TIER2 46200 * 3 = 138600
        PrcRatePublished zblj = row("ZBLJ");
        List<PrcRatePublishedPrice> zbljPrices = List.of(
                cell("TIER1", "1", null, "PMC", "FLAT", "48000.00"),
                cell("TIER2", "3", null, "PMC", "FLAT", "46200.00"));
        PricingFormulaCalculator.FormulaResult rZblj = PricingFormulaCalculator.evaluate(
                zblj, zbljPrices, new BigDecimal("8500"), new BigDecimal("8500"), null, "PMC", 3);
        assertThat(rZblj.freightCharge()).isEqualByComparingTo("138600.0000");

        // 4. BJMS 包机固定包价
        PrcRatePublished bjms = row("BJMS");
        PricingFormulaCalculator.FormulaResult rBjms = PricingFormulaCalculator.evaluate(
                bjms, List.of(cell("CHARTER", null, null, null, "FLAT", "680000.00")),
                new BigDecimal("42000"), new BigDecimal("42000"), null, null, 0);
        assertThat(rBjms.freightCharge()).isEqualByComparingTo("680000.0000");
    }

    @Test
    void tactCommissionShouldEnforceAllThreeConditionsStrictly() {
        // 满足全部三条件：TACT && Y && rate > 0
        BigDecimal ok = PricingFormulaCalculator.calculateTactCommission(
                "TACT", "Y", new BigDecimal("0.0500"), new BigDecimal("3624.00"), null);
        assertThat(ok).isEqualByComparingTo("181.20");

        // 非 TACT 一律跳过（0）
        assertThat(PricingFormulaCalculator.calculateTactCommission(
                "WEIGHTLEVEL", "Y", new BigDecimal("0.0500"), new BigDecimal("3624.00"), null))
                .isEqualByComparingTo("0.00");

        // feeType != Y 一律跳过（0）
        assertThat(PricingFormulaCalculator.calculateTactCommission(
                "TACT", "N", new BigDecimal("0.0500"), new BigDecimal("3624.00"), null))
                .isEqualByComparingTo("0.00");

        // grossFeeRate == null/0 取消硬编码 5%/4% 兜底（0）
        assertThat(PricingFormulaCalculator.calculateTactCommission(
                "TACT", "Y", null, new BigDecimal("3624.00"), null))
                .isEqualByComparingTo("0.00");
        assertThat(PricingFormulaCalculator.calculateTactCommission(
                "TACT", "Y", BigDecimal.ZERO, new BigDecimal("3624.00"), null))
                .isEqualByComparingTo("0.00");
    }

    private PrcRatePublished row(String meth) {
        PrcRatePublished r = new PrcRatePublished();
        r.setPricingMeth(meth);
        r.setMinCharge(BigDecimal.ZERO);
        return r;
    }

    private PrcRatePublishedPrice cell(String code, String wb, String density, String uld, String type, String price) {
        PrcRatePublishedPrice p = new PrcRatePublishedPrice();
        p.setBreakCode(code);
        p.setWeightBreak(wb != null ? new BigDecimal(wb) : null);
        p.setDensityCode(density);
        p.setUldType(uld);
        p.setPriceType(type);
        p.setUnitPrice(new BigDecimal(price));
        return p;
    }
}
