package com.omni.pricing.domain;

import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * 全计价方式运费公式与 TACT 佣金三条件守卫计算器。
 * <p>
 * 覆盖 {@code WEIGHTLEVEL}/{@code MDBL}/{@code DBSY}/{@code ZBLJ}/{@code DBLJ}/{@code DXLD}/{@code THLD}/{@code BJMS}/{@code BCMS}/{@code KCBC}
 * 全部计价公式，以及 TACT 手续费（佣金）三条件精确守卫：
 * {@code pricingMeth == TACT && agentFeeType == "Y" && grossFeeRate > 0}。
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class PricingFormulaCalculator {

    private PricingFormulaCalculator() {
    }

    /** 单条协议算价结果 */
    public record FormulaResult(
            boolean matched,
            String breakCode,
            BigDecimal unitPrice,
            BigDecimal freightCharge,
            String note) {
    }

    /**
     * 按协议计价方式计算主运费。
     */
    public static FormulaResult evaluate(
            PrcRatePublished row,
            List<PrcRatePublishedPrice> prices,
            BigDecimal billableWeight,
            BigDecimal tierWeight,
            String densityCode,
            String uldType,
            int uldCount) {

        if (row == null || prices == null || prices.isEmpty()) {
            return new FormulaResult(false, null, null, null, "协议无价格单元格");
        }
        String meth = row.getPricingMeth() == null ? "WEIGHTLEVEL" : row.getPricingMeth().trim().toUpperCase(Locale.ROOT);
        BigDecimal minFloor = row.getMinCharge() != null ? row.getMinCharge() : BigDecimal.ZERO;

        return switch (meth) {
            case "MDBL" -> evaluateDensityMatrix(prices, billableWeight, tierWeight, densityCode, minFloor);
            case "DBSY", "DBLJ", "DXLD" -> evaluateUldPivot(prices, billableWeight, uldType, Math.max(uldCount, 1), minFloor);
            case "ZBLJ" -> evaluateZbljBoardTier(prices, billableWeight, uldType, Math.max(uldCount, 1), minFloor);
            case "BJMS", "BCMS", "KCBC" -> evaluateCharterFlat(prices, billableWeight, minFloor, meth);
            default -> evaluateWeightLevel(prices, billableWeight, tierWeight, minFloor);
        };
    }

    /** 重量阶梯（WEIGHTLEVEL / THLD）：支持 M 最低收费 + 靠级取优 */
    private static FormulaResult evaluateWeightLevel(List<PrcRatePublishedPrice> prices,
                                                     BigDecimal billableWeight,
                                                     BigDecimal tierWeight,
                                                     BigDecimal minFloor) {
        BigDecimal mFloor = minFloor;
        for (PrcRatePublishedPrice p : prices) {
            if ("M".equalsIgnoreCase(p.getBreakCode()) || "FLAT".equalsIgnoreCase(p.getPriceType())) {
                if (p.getUnitPrice().compareTo(mFloor) > 0) {
                    mFloor = p.getUnitPrice();
                }
            }
        }
        List<PrcRatePublishedPrice> tiers = prices.stream()
                .filter(p -> !"M".equalsIgnoreCase(p.getBreakCode()) && !"FLAT".equalsIgnoreCase(p.getPriceType()))
                .sorted(Comparator.comparing(PrcRatePublishedPrice::getWeightBreak,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();

        PrcRatePublishedPrice direct = null;
        for (PrcRatePublishedPrice p : tiers) {
            BigDecimal wb = p.getWeightBreak() != null ? p.getWeightBreak() : BigDecimal.ZERO;
            if (tierWeight.compareTo(wb) >= 0) {
                direct = p;
            }
        }
        BigDecimal bestCharge = null;
        BigDecimal bestUnit = null;
        String bestBreak = null;
        if (direct != null) {
            bestCharge = billableWeight.multiply(direct.getUnitPrice()).setScale(4, RoundingMode.HALF_UP);
            bestUnit = direct.getUnitPrice().setScale(4, RoundingMode.HALF_UP);
            bestBreak = direct.getBreakCode();
        }
        // 靠级取优
        for (PrcRatePublishedPrice p : tiers) {
            BigDecimal wb = p.getWeightBreak() != null ? p.getWeightBreak() : BigDecimal.ZERO;
            if (wb.compareTo(billableWeight) > 0) {
                BigDecimal stepCharge = wb.multiply(p.getUnitPrice()).setScale(4, RoundingMode.HALF_UP);
                if (bestCharge == null || stepCharge.compareTo(bestCharge) < 0) {
                    bestCharge = stepCharge;
                    bestUnit = p.getUnitPrice().setScale(4, RoundingMode.HALF_UP);
                    bestBreak = p.getBreakCode() + "(靠级)";
                }
            }
        }

        if (bestCharge == null || mFloor.compareTo(bestCharge) > 0) {
            BigDecimal finalCharge = mFloor.setScale(4, RoundingMode.HALF_UP);
            BigDecimal effUnit = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? finalCharge.divide(billableWeight, 4, RoundingMode.HALF_UP) : finalCharge;
            return new FormulaResult(true, "M", effUnit, finalCharge, "重量阶梯命中最低收费M");
        }
        return new FormulaResult(true, bestBreak, bestUnit, bestCharge, "重量阶梯命中 " + bestBreak);
    }

    /** 密度比二维矩阵（MDBL）：按 densityCode 筛选后走重量阶梯 */
    private static FormulaResult evaluateDensityMatrix(List<PrcRatePublishedPrice> prices,
                                                       BigDecimal billableWeight,
                                                       BigDecimal tierWeight,
                                                       String densityCode,
                                                       BigDecimal minFloor) {
        List<PrcRatePublishedPrice> scoped = prices;
        if (StringUtils.hasText(densityCode)) {
            List<PrcRatePublishedPrice> exact = prices.stream()
                    .filter(p -> densityCode.equalsIgnoreCase(p.getDensityCode()))
                    .toList();
            if (!exact.isEmpty()) {
                scoped = exact;
            }
        }
        FormulaResult res = evaluateWeightLevel(scoped, billableWeight, tierWeight, minFloor);
        return new FormulaResult(res.matched(), res.breakCode(), res.unitPrice(), res.freightCharge(),
                "MDBL密度矩阵(" + (StringUtils.hasText(densityCode) ? densityCode : "DEFAULT") + ") " + res.note());
    }

    /** ULD 单板基重 + 超重单价（DBSY / DBLJ / DXLD） */
    private static FormulaResult evaluateUldPivot(List<PrcRatePublishedPrice> prices,
                                                  BigDecimal billableWeight,
                                                  String uldType,
                                                  int uldCount,
                                                  BigDecimal minFloor) {
        List<PrcRatePublishedPrice> scoped = StringUtils.hasText(uldType)
                ? prices.stream().filter(p -> !StringUtils.hasText(p.getUldType())
                || uldType.equalsIgnoreCase(p.getUldType())).toList()
                : prices;
        PrcRatePublishedPrice pivotRow = scoped.stream()
                .filter(p -> "PIVOT".equalsIgnoreCase(p.getPriceType()))
                .findFirst().orElse(null);
        if (pivotRow == null) {
            return evaluateWeightLevel(scoped, billableWeight, billableWeight, minFloor);
        }
        PrcRatePublishedPrice overRow = scoped.stream()
                .filter(p -> "OVER_PIVOT".equalsIgnoreCase(p.getPriceType()))
                .findFirst().orElse(null);

        BigDecimal pivotWeight = (pivotRow.getWeightBreak() != null ? pivotRow.getWeightBreak() : BigDecimal.ZERO)
                .multiply(BigDecimal.valueOf(uldCount));
        BigDecimal baseCharge = pivotRow.getUnitPrice().multiply(BigDecimal.valueOf(uldCount));
        BigDecimal overWeight = billableWeight.subtract(pivotWeight);
        BigDecimal overCharge = (overWeight.compareTo(BigDecimal.ZERO) > 0 && overRow != null)
                ? overWeight.multiply(overRow.getUnitPrice())
                : BigDecimal.ZERO;

        BigDecimal total = baseCharge.add(overCharge).max(minFloor).setScale(4, RoundingMode.HALF_UP);
        BigDecimal effUnit = billableWeight.compareTo(BigDecimal.ZERO) > 0
                ? total.divide(billableWeight, 4, RoundingMode.HALF_UP) : total;
        return new FormulaResult(true, "PIVOT+" + (overWeight.compareTo(BigDecimal.ZERO) > 0 ? "OVER" : "BASE"),
                effUnit, total, "ULD整板基重(" + pivotWeight.toPlainString() + "kg)+超重(" + overWeight.max(BigDecimal.ZERO).toPlainString() + "kg)");
    }

    /** 整板累计阶梯（ZBLJ） */
    private static FormulaResult evaluateZbljBoardTier(List<PrcRatePublishedPrice> prices,
                                                       BigDecimal billableWeight,
                                                       String uldType,
                                                       int uldCount,
                                                       BigDecimal minFloor) {
        List<PrcRatePublishedPrice> scoped = prices.stream()
                .filter(p -> !StringUtils.hasText(uldType) || !StringUtils.hasText(p.getUldType())
                        || uldType.equalsIgnoreCase(p.getUldType()))
                .sorted(Comparator.comparing(PrcRatePublishedPrice::getWeightBreak,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        PrcRatePublishedPrice matched = null;
        for (PrcRatePublishedPrice p : scoped) {
            BigDecimal tierBoards = p.getWeightBreak() != null ? p.getWeightBreak() : BigDecimal.ONE;
            if (BigDecimal.valueOf(uldCount).compareTo(tierBoards) >= 0) {
                matched = p;
            }
        }
        if (matched == null && !scoped.isEmpty()) {
            matched = scoped.getFirst();
        }
        if (matched == null) {
            return new FormulaResult(false, null, null, null, "ZBLJ无可用板数档位");
        }
        BigDecimal total = matched.getUnitPrice().multiply(BigDecimal.valueOf(uldCount))
                .max(minFloor).setScale(4, RoundingMode.HALF_UP);
        BigDecimal effUnit = billableWeight.compareTo(BigDecimal.ZERO) > 0
                ? total.divide(billableWeight, 4, RoundingMode.HALF_UP) : total;
        return new FormulaResult(true, matched.getBreakCode(), effUnit, total,
                "ZBLJ整板累计命中" + matched.getBreakCode() + "×" + uldCount + "板");
    }

    /** 包机/包舱/客改货包舱（BJMS / BCMS / KCBC） */
    private static FormulaResult evaluateCharterFlat(List<PrcRatePublishedPrice> prices,
                                                     BigDecimal billableWeight,
                                                     BigDecimal minFloor,
                                                     String meth) {
        PrcRatePublishedPrice flat = prices.stream()
                .filter(p -> "FLAT".equalsIgnoreCase(p.getPriceType()))
                .findFirst().orElse(null);
        if (flat != null) {
            BigDecimal total = flat.getUnitPrice().max(minFloor).setScale(4, RoundingMode.HALF_UP);
            BigDecimal effUnit = billableWeight.compareTo(BigDecimal.ZERO) > 0
                    ? total.divide(billableWeight, 4, RoundingMode.HALF_UP) : total;
            return new FormulaResult(true, flat.getBreakCode(), effUnit, total, meth + "固定包价");
        }
        return evaluateWeightLevel(prices, billableWeight, billableWeight, minFloor);
    }

    /**
     * TACT 代理手续费（佣金）三条件精确守卫：
     * 必须同时满足 ① {@code pricingMeth == TACT} ② {@code agentFeeType == "Y"} ③ {@code grossFeeRate > 0}，
     * 取消任何硬编码 5%/4% 兜底，金额按区域精度 {@code HANDLE} 场景修约。
     */
    public static BigDecimal calculateTactCommission(String pricingMeth,
                                                     String agentFeeType,
                                                     BigDecimal grossFeeRate,
                                                     BigDecimal freightCharge,
                                                     Function<BigDecimal, BigDecimal> handleRounder) {
        if (!"TACT".equalsIgnoreCase(pricingMeth)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (!"Y".equalsIgnoreCase(agentFeeType)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (grossFeeRate == null || grossFeeRate.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (freightCharge == null || freightCharge.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal raw = freightCharge.multiply(grossFeeRate);
        return handleRounder != null ? handleRounder.apply(raw) : raw.setScale(2, RoundingMode.HALF_UP);
    }
}
