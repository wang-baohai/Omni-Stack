package com.omni.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 零漂移分摊保持器（IncomePreallocationKeeper）：
 * 按键确定性排序、倒序四舍五入、首项吸收尾差，严格保证 {@code sum(allocated) == totalAmount}。
 *
 * @author Omni-Stack Team
 */
public final class IncomePreallocationKeeper {

    private IncomePreallocationKeeper() {
    }

    /** 待分摊目标项 */
    public record AllocTarget(String key, BigDecimal weight) {
    }

    /**
     * 执行确定性零漂移分摊。
     *
     * @param totalAmount 总金额
     * @param targets     分摊项（按 key 升序确定性排序）
     * @param scale       保留小数位
     * @return key -> 分摊后金额（保证总和与 totalAmount 按 scale 舍入值完全一致）
     */
    public static Map<String, BigDecimal> allocate(BigDecimal totalAmount, List<AllocTarget> targets, int scale) {
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        if (targets == null || targets.isEmpty()) {
            return result;
        }
        BigDecimal total = totalAmount != null
                ? totalAmount.setScale(scale, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);

        List<AllocTarget> sorted = new ArrayList<>(targets);
        sorted.sort(Comparator.comparing(AllocTarget::key));

        BigDecimal totalWeight = sorted.stream()
                .map(t -> t.weight() != null && t.weight().compareTo(BigDecimal.ZERO) > 0 ? t.weight() : BigDecimal.ONE)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal[] allocated = new BigDecimal[sorted.size()];
        BigDecimal tailSum = BigDecimal.ZERO;

        // 倒序四舍五入，第 0 项吸收全部尾差（与参考仓首票吸收尾差保持完全一致）
        for (int i = sorted.size() - 1; i >= 1; i--) {
            BigDecimal w = sorted.get(i).weight() != null && sorted.get(i).weight().compareTo(BigDecimal.ZERO) > 0
                    ? sorted.get(i).weight() : BigDecimal.ONE;
            BigDecimal share = total.multiply(w).divide(totalWeight, scale, RoundingMode.HALF_UP);
            allocated[i] = share;
            tailSum = tailSum.add(share);
        }
        allocated[0] = total.subtract(tailSum).setScale(scale, RoundingMode.HALF_UP);

        for (int i = 0; i < sorted.size(); i++) {
            result.put(sorted.get(i).key(), allocated[i]);
        }
        return result;
    }
}
