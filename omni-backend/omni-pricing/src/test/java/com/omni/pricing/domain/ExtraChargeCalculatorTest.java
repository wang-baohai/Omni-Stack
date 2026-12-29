package com.omni.pricing.domain;

import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcRuleTactExtra;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ExtraChargeCalculator} 单元测试：5 类计费单位、上下限夹紧、IS_ALL_IN 仅收 AW、全局单次 AW、TACT 排除与 ADDITIONAL 合并。
 */
class ExtraChargeCalculatorTest {

    @Test
    void shouldCalculateAllFiveUnitsClampBoundsExcludeOnTactAndMergeAdditional() {
        List<PrcExtraChargeRate> rates = List.of(
                extra("MY", "燃油", "EXTRA", "C", "3.20", null, "50.00", null),
                extra("MS", "安检", "EXTRA", "C", "0.80", null, "60.00", "200.00"),
                extra("AW", "制单费", "EXTRA", "T", "50.00", null, "50.00", "50.00"),
                extra("SC", "件数服务", "SERVICE", "J", "25.00", null, null, null),
                extra("CG", "冷链毛重", "EXTRA", "K", "1.50", "20.00", null, null)
        );
        PrcRuleTactExtra tactRule = new PrcRuleTactExtra();
        tactRule.setDi("I");
        tactRule.setOrigin("PVG");
        tactRule.setDest("LAX");
        tactRule.setCarrierCode("MU");
        tactRule.setExcludedExtraCodes("SC");
        tactRule.setStatus("ACTIVE");

        PrcAwbAdditionalFee addFee = new PrcAwbAdditionalFee();
        addFee.setFeeNo("ADD-001");
        addFee.setExtraCode("XH");
        addFee.setAmount(new BigDecimal("180.00"));
        addFee.setCurrencyCode("CNY");
        addFee.setReason("手工装卸费");
        addFee.setStatus("ACTIVE");

        // 1. TACT 命中时排除 SC，MS=300*0.8=240 被封顶为 200，CG minWeight=20 > gross 15 => 30，附加费合并
        ExtraChargeCalculator.CalcContext tactCtx = new ExtraChargeCalculator.CalcContext(
                "I", "PVG", "LAX", "MU", null,
                new BigDecimal("300"), new BigDecimal("15"), new BigDecimal("250"), 4,
                false, true, Set.of(), false);
        List<PricingSpecialDtos.ExtraChargeItemVO> items = ExtraChargeCalculator.calculate(
                rates, List.of(tactRule), List.of(addFee), tactCtx, null);
        assertThat(items).extracting(PricingSpecialDtos.ExtraChargeItemVO::extraCode)
                .containsExactly("MY", "MS", "AW", "CG", "XH");
        assertThat(items.stream().filter(i -> "MS".equals(i.extraCode())).findFirst().orElseThrow().amount())
                .isEqualTo("200.00");
        assertThat(items.stream().filter(i -> "CG".equals(i.extraCode())).findFirst().orElseThrow().amount())
                .isEqualTo("30.00");

        // 2. IS_ALL_IN = true 仅收 AW（外加独立 ADDITIONAL），若 awAlreadyCharged=true 则 AW 也不再重复收
        ExtraChargeCalculator.CalcContext allInCtx = new ExtraChargeCalculator.CalcContext(
                "I", "PVG", "LAX", "MU", null,
                new BigDecimal("300"), new BigDecimal("300"), new BigDecimal("300"), 4,
                true, false, Set.of(), false);
        List<PricingSpecialDtos.ExtraChargeItemVO> allInItems = ExtraChargeCalculator.calculate(
                rates, List.of(), List.of(), allInCtx, null);
        assertThat(allInItems).extracting(PricingSpecialDtos.ExtraChargeItemVO::extraCode).containsExactly("AW");

        ExtraChargeCalculator.CalcContext addonLegCtx = new ExtraChargeCalculator.CalcContext(
                "I", "SHA", "PVG", "MU", null,
                new BigDecimal("300"), new BigDecimal("300"), new BigDecimal("300"), 4,
                true, false, Set.of(), true);
        assertThat(ExtraChargeCalculator.calculate(rates, List.of(), List.of(), addonLegCtx, null)).isEmpty();
    }

    private PrcExtraChargeRate extra(String code, String name, String cat, String unit,
                                     String price, String minW, String minC, String maxC) {
        PrcExtraChargeRate r = new PrcExtraChargeRate();
        r.setExtraCode(code);
        r.setExtraName(name);
        r.setChargeCategory(cat);
        r.setDi("I");
        r.setChargeUnit(unit);
        r.setUnitPrice(new BigDecimal(price));
        r.setMinWeight(minW != null ? new BigDecimal(minW) : null);
        r.setMinCharge(minC != null ? new BigDecimal(minC) : null);
        r.setMaxCharge(maxC != null ? new BigDecimal(maxC) : null);
        r.setCurrencyCode("CNY");
        r.setStatus("ACTIVE");
        return r;
    }
}
