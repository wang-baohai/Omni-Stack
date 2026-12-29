package com.omni.pricing.domain;

import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcRuleTactExtra;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 杂费、服务费与单票额外费用计算器。
 * <p>
 * 规则：
 * <ul>
 *     <li>支持 5 类计费单位：{@code C} 计费重、{@code J} 件数、{@code T} 每票、{@code K} 毛重、{@code D} 体积重；</li>
 *     <li>支持 {@code minWeight} 数量下限与 {@code minCharge}/{@code maxCharge} 费用上下限夹紧；</li>
 *     <li>{@code IS_ALL_IN = 1} 时仅收取制单费 {@code AW}，其余常规杂费跳过；</li>
 *     <li>多航段（主航段 + Add-on）合并计费时 {@code AW} 全局仅收一次；</li>
 *     <li>命中 TACT 运价时应用 {@code prc_rule_tact_extra} 排除清单；</li>
 *     <li>追加单票 {@code ADDITIONAL} 额外费用（不受 All-In 常规杂费屏蔽影响）。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class ExtraChargeCalculator {

    private ExtraChargeCalculator() {
    }

    /** 杂费计算输入上下文 */
    public record CalcContext(
            String di,
            String origin,
            String dest,
            String carrierCode,
            String splCode,
            BigDecimal chargeableWeight,
            BigDecimal grossWeight,
            BigDecimal volumeWeight,
            int pieces,
            boolean isAllIn,
            boolean isTactRate,
            Set<String> allowedExtraCodes,
            boolean awAlreadyCharged) {
    }

    /**
     * 计算单航段常规杂费/服务费并可选合入单票 ADDITIONAL 附加费。
     *
     * @param rates           有效杂费费率候选
     * @param tactExclusions  TACT 杂费排除规则
     * @param additionalFees  单票 ADDITIONAL 费用列表（可为空）
     * @param ctx             计算上下文
     * @param extraRounder    区域精度修约函数（场景 EXTRA）
     * @return 杂费明细列表
     */
    public static List<PricingSpecialDtos.ExtraChargeItemVO> calculate(
            List<PrcExtraChargeRate> rates,
            List<PrcRuleTactExtra> tactExclusions,
            List<PrcAwbAdditionalFee> additionalFees,
            CalcContext ctx,
            Function<BigDecimal, BigDecimal> extraRounder) {

        Function<BigDecimal, BigDecimal> rounder = extraRounder != null
                ? extraRounder
                : v -> v.setScale(2, RoundingMode.HALF_UP);

        Set<String> excludedCodes = ctx.isTactRate()
                ? resolveTactExcludedCodes(tactExclusions, ctx)
                : Set.of();

        List<PricingSpecialDtos.ExtraChargeItemVO> result = new ArrayList<>();
        Set<String> chargedCodes = new LinkedHashSet<>();
        boolean awCharged = ctx.awAlreadyCharged();

        if (rates != null) {
            // 航线更精确者优先（origin+dest > origin > wildcard）
            List<PrcExtraChargeRate> sorted = rates.stream()
                    .filter(r -> matchesRate(r, ctx))
                    .sorted((a, b) -> Integer.compare(specificityScore(b), specificityScore(a)))
                    .toList();

            for (PrcExtraChargeRate rate : sorted) {
                String code = rate.getExtraCode().trim().toUpperCase(Locale.ROOT);
                if (chargedCodes.contains(code)) {
                    continue;
                }
                if (ctx.isAllIn() && !"AW".equals(code)) {
                    continue;
                }
                if ("AW".equals(code) && awCharged) {
                    continue;
                }
                if (ctx.isTactRate() && excludedCodes.contains(code)) {
                    continue;
                }
                if (ctx.allowedExtraCodes() != null && !ctx.allowedExtraCodes().isEmpty()
                        && !ctx.allowedExtraCodes().contains(code)) {
                    continue;
                }

                BigDecimal qty = resolveQuantity(rate.getChargeUnit(), ctx);
                if (rate.getMinWeight() != null && qty.compareTo(rate.getMinWeight()) < 0
                        && !"T".equalsIgnoreCase(rate.getChargeUnit())) {
                    qty = rate.getMinWeight();
                }

                BigDecimal raw = qty.multiply(rate.getUnitPrice());
                if (rate.getMinCharge() != null && raw.compareTo(rate.getMinCharge()) < 0) {
                    raw = rate.getMinCharge();
                }
                if (rate.getMaxCharge() != null && raw.compareTo(rate.getMaxCharge()) > 0) {
                    raw = rate.getMaxCharge();
                }
                BigDecimal finalAmount = rounder.apply(raw);

                chargedCodes.add(code);
                if ("AW".equals(code)) {
                    awCharged = true;
                }
                result.add(new PricingSpecialDtos.ExtraChargeItemVO(
                        code,
                        rate.getExtraName(),
                        rate.getChargeCategory(),
                        rate.getChargeUnit(),
                        qty.setScale(3, RoundingMode.HALF_UP).toPlainString(),
                        rate.getUnitPrice().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                        finalAmount.toPlainString(),
                        rate.getCurrencyCode(),
                        "RATE_TABLE"));
            }
        }

        // 合并单票 ADDITIONAL 费用
        if (additionalFees != null) {
            for (PrcAwbAdditionalFee fee : additionalFees) {
                if (!"ACTIVE".equalsIgnoreCase(fee.getStatus())) {
                    continue;
                }
                BigDecimal amt = rounder.apply(fee.getAmount());
                result.add(new PricingSpecialDtos.ExtraChargeItemVO(
                        fee.getExtraCode().trim().toUpperCase(Locale.ROOT),
                        fee.getReason(),
                        "ADDITIONAL",
                        "T",
                        "1.000",
                        amt.toPlainString(),
                        amt.toPlainString(),
                        fee.getCurrencyCode(),
                        "AWB_ADDITIONAL:" + fee.getFeeNo()));
            }
        }

        return result;
    }

    private static BigDecimal resolveQuantity(String unit, CalcContext ctx) {
        String u = unit == null ? "C" : unit.trim().toUpperCase(Locale.ROOT);
        return switch (u) {
            case "C" -> safe(ctx.chargeableWeight());
            case "K" -> safe(ctx.grossWeight());
            case "D" -> safe(ctx.volumeWeight());
            case "J" -> BigDecimal.valueOf(Math.max(ctx.pieces(), 1));
            case "T" -> BigDecimal.ONE;
            default -> safe(ctx.chargeableWeight());
        };
    }

    private static boolean matchesRate(PrcExtraChargeRate r, CalcContext ctx) {
        if (!"ACTIVE".equalsIgnoreCase(r.getStatus())) {
            return false;
        }
        if (StringUtils.hasText(r.getDi()) && !r.getDi().equalsIgnoreCase(ctx.di())) {
            return false;
        }
        if (StringUtils.hasText(r.getOrigin()) && !r.getOrigin().equalsIgnoreCase(ctx.origin())) {
            return false;
        }
        if (StringUtils.hasText(r.getDest()) && !r.getDest().equalsIgnoreCase(ctx.dest())) {
            return false;
        }
        if (StringUtils.hasText(r.getCarrierCode()) && StringUtils.hasText(ctx.carrierCode())
                && !r.getCarrierCode().equalsIgnoreCase(ctx.carrierCode())) {
            return false;
        }
        return !StringUtils.hasText(r.getSplCode())
                || (StringUtils.hasText(ctx.splCode()) && r.getSplCode().equalsIgnoreCase(ctx.splCode()));
    }

    private static int specificityScore(PrcExtraChargeRate r) {
        int score = 0;
        if (StringUtils.hasText(r.getOrigin())) {
            score += 4;
        }
        if (StringUtils.hasText(r.getDest())) {
            score += 4;
        }
        if (StringUtils.hasText(r.getCarrierCode())) {
            score += 2;
        }
        if (StringUtils.hasText(r.getSplCode())) {
            score += 1;
        }
        return score;
    }

    private static Set<String> resolveTactExcludedCodes(List<PrcRuleTactExtra> rules, CalcContext ctx) {
        if (rules == null || rules.isEmpty()) {
            return Set.of();
        }
        Set<String> excluded = new LinkedHashSet<>();
        for (PrcRuleTactExtra rule : rules) {
            if (!"ACTIVE".equalsIgnoreCase(rule.getStatus())) {
                continue;
            }
            if (StringUtils.hasText(rule.getDi()) && !rule.getDi().equalsIgnoreCase(ctx.di())) {
                continue;
            }
            if (StringUtils.hasText(rule.getOrigin()) && !rule.getOrigin().equalsIgnoreCase(ctx.origin())) {
                continue;
            }
            if (StringUtils.hasText(rule.getDest()) && !rule.getDest().equalsIgnoreCase(ctx.dest())) {
                continue;
            }
            if (StringUtils.hasText(rule.getCarrierCode()) && StringUtils.hasText(ctx.carrierCode())
                    && !rule.getCarrierCode().equalsIgnoreCase(ctx.carrierCode())) {
                continue;
            }
            if (StringUtils.hasText(rule.getExcludedExtraCodes())) {
                excluded.addAll(Arrays.stream(rule.getExcludedExtraCodes().split(","))
                        .map(String::trim)
                        .filter(StringUtils::hasText)
                        .map(s -> s.toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet()));
            }
        }
        return excluded;
    }

    private static BigDecimal safe(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
