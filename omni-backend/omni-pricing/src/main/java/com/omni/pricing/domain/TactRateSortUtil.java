package com.omni.pricing.domain;

import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * TACT 公布运价期次过滤、组内排序与靠级取优工具类。
 * <p>
 * 吸收最新生产级规则：
 * <ol>
 *     <li>国际单（{@code di == "I"}）执行优先级评分：{@code cargoCode} 非空 +10、{@code carrierCode} 非空 +1
 *         → 手工协议 {@code agmId DESC} → {@code effectiveDate DESC} → {@code period DESC}，
 *         锁定队首 {@code topPeriod} 后仅保留同 {@code period} 候选，杜绝新旧两期 IATA TACT 混算；</li>
 *     <li>组内排序：SCR（非空品名）在前、GCR 在后，同组 {@code M} 置顶随后按 {@code weightBreak ASC}；
 *         外航兜底（{@code TACT_O}）追加 {@code unitPrice ASC}，确保同重量档选中最高价；</li>
 *     <li>本航司 {@code TACT_N} 优先于外航兜底 {@code TACT_O}；内部按 SCR → 父品名 → GCR → M 靠级取优，
 *         应用特货 N/M 倍率并显式回写 {@code actualRateClass}（{@code S/M/N/Q/C}）。</li>
 * </ol>
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class TactRateSortUtil {

    private TactRateSortUtil() {
    }

    /**
     * 对 TACT 候选列表执行国际期次锁定过滤与组内排序。
     *
     * @param candidates      原始候选
     * @param di              国际 I / 国内 D
     * @param isForeignBucket 是否外航兜底桶（TACT_O）
     * @return 过滤排序后的候选列表
     */
    public static List<PrcTactRate> filterAndSort(List<PrcTactRate> candidates, String di, boolean isForeignBucket) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<PrcTactRate> working = new ArrayList<>(candidates);

        // 国际单：评分 → agmId DESC → effectiveDate DESC → period DESC，锁定队首 period
        if ("I".equalsIgnoreCase(di)) {
            working.sort(Comparator
                    .comparingInt(TactRateSortUtil::internationalPriorityScore).reversed()
                    .thenComparing((PrcTactRate r) -> r.getAgmId() != null ? 1 : 0, Comparator.reverseOrder())
                    .thenComparing(PrcTactRate::getAgmId, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(PrcTactRate::getEffectiveDate, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(PrcTactRate::getPeriod, Comparator.nullsLast(Comparator.reverseOrder())));

            String topPeriod = working.getFirst().getPeriod();
            if (StringUtils.hasText(topPeriod)) {
                working = working.stream()
                        .filter(r -> topPeriod.equals(r.getPeriod()))
                        .collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
            }
        }

        Comparator<PrcTactRate> intraComparator = Comparator
                .comparingInt((PrcTactRate r) -> StringUtils.hasText(r.getCargoCode()) ? 0 : 1)
                .thenComparingInt(r -> isMinClass(r) ? 0 : 1)
                .thenComparing(PrcTactRate::getWeightBreak, Comparator.nullsFirst(Comparator.naturalOrder()));

        if (isForeignBucket) {
            // 外航 TACT_O 追加 unitPrice ASC，使同重量档末项为最高价（供取高价逻辑选中）
            intraComparator = intraComparator.thenComparing(
                    PrcTactRate::getUnitPrice, Comparator.nullsFirst(Comparator.naturalOrder()));
        }

        working.sort(intraComparator);
        return working;
    }

    /**
     * 计算 TACT 公布运价（先本航司 TACT_N 后外航最高价 TACT_O，支持 SCR→父品名→GCR→M 靠级取优与特货倍率）。
     */
    public static PricingSpecialDtos.TactCalcResult evaluateTact(
            List<PrcTactRate> allCandidates,
            String di,
            String ownCarrierCode,
            String cargoCode,
            String parentCargoCode,
            BigDecimal billableWeight,
            PrcSpecialCargoRate specialCargoRate) {

        if (allCandidates == null || allCandidates.isEmpty()) {
            return new PricingSpecialDtos.TactCalcResult(
                    false, null, null, null, null, null, null, null, null, null, "CNY", "无可用 TACT 运价");
        }

        // 1. 分离本航司桶（TACT_N：匹配本航司或通用空航司）与外航兜底桶（TACT_O）
        List<PrcTactRate> ownBucket = allCandidates.stream()
                .filter(r -> !StringUtils.hasText(r.getCarrierCode())
                        || !StringUtils.hasText(ownCarrierCode)
                        || r.getCarrierCode().equalsIgnoreCase(ownCarrierCode))
                .toList();
        List<PrcTactRate> foreignBucket = allCandidates.stream()
                .filter(r -> StringUtils.hasText(r.getCarrierCode())
                        && StringUtils.hasText(ownCarrierCode)
                        && !r.getCarrierCode().equalsIgnoreCase(ownCarrierCode))
                .toList();

        PricingSpecialDtos.TactCalcResult ownResult = evaluateBucket(
                filterAndSort(ownBucket, di, false), "TACT_N", cargoCode, parentCargoCode,
                billableWeight, specialCargoRate, false);
        if (ownResult.matched()) {
            return ownResult;
        }

        return evaluateBucket(
                filterAndSort(foreignBucket, di, true), "TACT_O", cargoCode, parentCargoCode,
                billableWeight, specialCargoRate, true);
    }

    private static PricingSpecialDtos.TactCalcResult evaluateBucket(
            List<PrcTactRate> sortedCandidates,
            String bucketName,
            String cargoCode,
            String parentCargoCode,
            BigDecimal billableWeight,
            PrcSpecialCargoRate splRate,
            boolean pickHighestOnTie) {

        if (sortedCandidates.isEmpty()) {
            return new PricingSpecialDtos.TactCalcResult(
                    false, null, bucketName, null, null, null, null, null, null, null, "CNY", "该桶无候选");
        }

        // 特殊货物 S 级：当存在特货倍率配置时，优先执行 TACT N×N倍率 vs (TACT M×M倍率 / agentMOverride / floor)
        if (splRate != null) {
            PricingSpecialDtos.TactCalcResult splResult = evaluateSpecialCargoSClass(
                    sortedCandidates, bucketName, billableWeight, splRate, pickHighestOnTie);
            if (splResult.matched()) {
                return splResult;
            }
        }

        // 1) SCR 精确品名
        if (StringUtils.hasText(cargoCode)) {
            List<PrcTactRate> scr = sortedCandidates.stream()
                    .filter(r -> cargoCode.equalsIgnoreCase(r.getCargoCode()))
                    .toList();
            PricingSpecialDtos.TactCalcResult res = evaluateTierGroup(scr, bucketName, billableWeight, pickHighestOnTie);
            if (res.matched()) {
                return res;
            }
        }

        // 2) SCR 父品名回退
        if (StringUtils.hasText(parentCargoCode)) {
            List<PrcTactRate> parentScr = sortedCandidates.stream()
                    .filter(r -> parentCargoCode.equalsIgnoreCase(r.getCargoCode())
                            || parentCargoCode.equalsIgnoreCase(r.getParentCargoCode()))
                    .toList();
            PricingSpecialDtos.TactCalcResult res = evaluateTierGroup(parentScr, bucketName, billableWeight, pickHighestOnTie);
            if (res.matched()) {
                return res;
            }
        }

        // 3) GCR（cargoCode 为空）含 M 最低收费 + N/Q 靠级取优
        List<PrcTactRate> gcr = sortedCandidates.stream()
                .filter(r -> !StringUtils.hasText(r.getCargoCode()))
                .toList();
        return evaluateTierGroup(gcr, bucketName, billableWeight, pickHighestOnTie);
    }

    private static PricingSpecialDtos.TactCalcResult evaluateSpecialCargoSClass(
            List<PrcTactRate> sortedCandidates,
            String bucketName,
            BigDecimal billableWeight,
            PrcSpecialCargoRate splRate,
            boolean pickHighestOnTie) {

        List<PrcTactRate> gcr = sortedCandidates.stream()
                .filter(r -> !StringUtils.hasText(r.getCargoCode()))
                .toList();
        PrcTactRate nRate = pickByRateClass(gcr, "N", pickHighestOnTie);
        PrcTactRate mRate = pickByRateClass(gcr, "M", pickHighestOnTie);
        if (nRate == null) {
            return new PricingSpecialDtos.TactCalcResult(
                    false, null, bucketName, null, null, null, null, null, null, null, "CNY", "特货缺少 TACT N 级运价");
        }

        BigDecimal nMult = splRate.getNMultiplier() != null ? splRate.getNMultiplier() : BigDecimal.ONE;
        BigDecimal mMult = splRate.getMMultiplier() != null ? splRate.getMMultiplier() : BigDecimal.ONE;
        BigDecimal sUnitPrice = nRate.getUnitPrice().multiply(nMult).setScale(4, RoundingMode.HALF_UP);
        BigDecimal sWeightCharge = billableWeight.multiply(sUnitPrice).setScale(4, RoundingMode.HALF_UP);

        BigDecimal mCharge = mRate != null
                ? mRate.getUnitPrice().multiply(mMult).setScale(4, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        if (splRate.getAgentMOverride() != null && splRate.getAgentMOverride().compareTo(mCharge) > 0) {
            mCharge = splRate.getAgentMOverride().setScale(4, RoundingMode.HALF_UP);
        }
        if (splRate.getMinChargeFloor() != null && splRate.getMinChargeFloor().compareTo(mCharge) > 0) {
            mCharge = splRate.getMinChargeFloor().setScale(4, RoundingMode.HALF_UP);
        }

        boolean downgradedToM = mCharge.compareTo(sWeightCharge) > 0;
        BigDecimal finalCharge = downgradedToM ? mCharge : sWeightCharge;
        BigDecimal finalUnitPrice = downgradedToM
                ? (billableWeight.compareTo(BigDecimal.ZERO) > 0
                ? finalCharge.divide(billableWeight, 4, RoundingMode.HALF_UP) : finalCharge)
                : sUnitPrice;
        String actualRateClass = downgradedToM ? "M" : "S";

        return new PricingSpecialDtos.TactCalcResult(
                true,
                downgradedToM && mRate != null ? mRate.getId() : nRate.getId(),
                bucketName,
                nRate.getPeriod(),
                actualRateClass,
                nRate.getCarrierCode(),
                splRate.getSplCode(),
                downgradedToM ? "M" : "S(" + nMult.stripTrailingZeros().toPlainString() + "x)",
                finalUnitPrice,
                finalCharge,
                nRate.getCurrencyCode(),
                downgradedToM ? "特货命中最低运费底线降级为M" : "特货命中TACT S级倍率计费");
    }

    private static PricingSpecialDtos.TactCalcResult evaluateTierGroup(
            List<PrcTactRate> groupRates,
            String bucketName,
            BigDecimal billableWeight,
            boolean pickHighestOnTie) {

        if (groupRates.isEmpty()) {
            return new PricingSpecialDtos.TactCalcResult(
                    false, null, bucketName, null, null, null, null, null, null, null, "CNY", "组内无候选");
        }

        PrcTactRate mRate = pickByRateClass(groupRates, "M", pickHighestOnTie);
        List<PrcTactRate> weightRates = groupRates.stream()
                .filter(r -> !isMinClass(r))
                .toList();

        // 去重同重量分界：外航 TACT_O 取高价（因已按 unitPrice ASC 排序，后项覆写前项）；本航司取低价
        List<PrcTactRate> deduped = new ArrayList<>();
        for (PrcTactRate r : weightRates) {
            BigDecimal wb = r.getWeightBreak() != null ? r.getWeightBreak() : BigDecimal.ZERO;
            int existingIdx = -1;
            for (int i = 0; i < deduped.size(); i++) {
                BigDecimal ewb = deduped.get(i).getWeightBreak() != null ? deduped.get(i).getWeightBreak() : BigDecimal.ZERO;
                if (ewb.compareTo(wb) == 0) {
                    existingIdx = i;
                    break;
                }
            }
            if (existingIdx < 0) {
                deduped.add(r);
            } else {
                PrcTactRate prev = deduped.get(existingIdx);
                boolean replace = pickHighestOnTie
                        ? r.getUnitPrice().compareTo(prev.getUnitPrice()) >= 0
                        : r.getUnitPrice().compareTo(prev.getUnitPrice()) < 0;
                if (replace) {
                    deduped.set(existingIdx, r);
                }
            }
        }

        PrcTactRate bestRate = null;
        BigDecimal bestCharge = null;
        String appliedBreak = null;

        // 1. 当前可达最高分界点
        PrcTactRate directRate = null;
        for (PrcTactRate r : deduped) {
            BigDecimal wb = r.getWeightBreak() != null ? r.getWeightBreak() : BigDecimal.ZERO;
            if (billableWeight.compareTo(wb) >= 0) {
                directRate = r;
            }
        }
        if (directRate != null) {
            bestRate = directRate;
            bestCharge = billableWeight.multiply(directRate.getUnitPrice()).setScale(4, RoundingMode.HALF_UP);
            appliedBreak = formatBreakLabel(directRate);
        }

        // 2. 靠级取优：如果向上靠一档重量（按档位起点计费）总价更低，则取靠级价
        for (PrcTactRate r : deduped) {
            BigDecimal wb = r.getWeightBreak() != null ? r.getWeightBreak() : BigDecimal.ZERO;
            if (wb.compareTo(billableWeight) > 0) {
                BigDecimal stepCharge = wb.multiply(r.getUnitPrice()).setScale(4, RoundingMode.HALF_UP);
                if (bestCharge == null || stepCharge.compareTo(bestCharge) < 0) {
                    bestCharge = stepCharge;
                    bestRate = r;
                    appliedBreak = formatBreakLabel(r) + "(靠级)";
                }
            }
        }

        // 3. M 最低收费保底
        if (mRate != null) {
            BigDecimal minCharge = mRate.getUnitPrice().setScale(4, RoundingMode.HALF_UP);
            if (bestCharge == null || minCharge.compareTo(bestCharge) > 0) {
                BigDecimal effUnit = billableWeight.compareTo(BigDecimal.ZERO) > 0
                        ? minCharge.divide(billableWeight, 4, RoundingMode.HALF_UP) : minCharge;
                return new PricingSpecialDtos.TactCalcResult(
                        true, mRate.getId(), bucketName, mRate.getPeriod(), "M",
                        mRate.getCarrierCode(), mRate.getCargoCode(), "M",
                        effUnit, minCharge, mRate.getCurrencyCode(), "命中TACT最低收费M");
            }
        }

        if (bestRate == null || bestCharge == null) {
            return new PricingSpecialDtos.TactCalcResult(
                    false, null, bucketName, null, null, null, null, null, null, null, "CNY", "无匹配重量分界");
        }

        String actualClass = StringUtils.hasText(bestRate.getCargoCode())
                ? "C" : (StringUtils.hasText(bestRate.getRateClass()) ? bestRate.getRateClass().toUpperCase() : "Q");
        return new PricingSpecialDtos.TactCalcResult(
                true, bestRate.getId(), bucketName, bestRate.getPeriod(), actualClass,
                bestRate.getCarrierCode(), bestRate.getCargoCode(), appliedBreak,
                bestRate.getUnitPrice().setScale(4, RoundingMode.HALF_UP),
                bestCharge, bestRate.getCurrencyCode(),
                "命中" + bucketName + " " + actualClass + "级(" + appliedBreak + ")");
    }

    private static PrcTactRate pickByRateClass(List<PrcTactRate> list, String rateClass, boolean pickHighest) {
        return list.stream()
                .filter(r -> rateClass.equalsIgnoreCase(r.getRateClass()))
                .reduce((a, b) -> {
                    int cmp = a.getUnitPrice().compareTo(b.getUnitPrice());
                    return pickHighest ? (cmp >= 0 ? a : b) : (cmp <= 0 ? a : b);
                })
                .orElse(null);
    }

    private static int internationalPriorityScore(PrcTactRate rate) {
        int score = 0;
        if (StringUtils.hasText(rate.getCargoCode())) {
            score += 10;
        }
        if (StringUtils.hasText(rate.getCarrierCode())) {
            score += 1;
        }
        return score;
    }

    private static boolean isMinClass(PrcTactRate r) {
        return "M".equalsIgnoreCase(r.getRateClass()) || r.getWeightBreak() == null;
    }

    private static String formatBreakLabel(PrcTactRate r) {
        if (isMinClass(r)) {
            return "M";
        }
        if ("N".equalsIgnoreCase(r.getRateClass()) || r.getWeightBreak().compareTo(BigDecimal.ZERO) == 0) {
            return "N";
        }
        return (StringUtils.hasText(r.getRateClass()) ? r.getRateClass() : "Q")
                + r.getWeightBreak().stripTrailingZeros().toPlainString();
    }

    /** 校验某条 TACT 费率在目标日期是否有效 */
    public static boolean isEffectiveOn(PrcTactRate r, LocalDate date) {
        if (r == null || !"ACTIVE".equalsIgnoreCase(r.getStatus())) {
            return false;
        }
        LocalDate d = Objects.requireNonNullElse(date, LocalDate.now());
        return (r.getEffectiveDate() == null || !d.isBefore(r.getEffectiveDate()))
                && (r.getExpireDate() == null || !d.isAfter(r.getExpireDate()));
    }
}
