package com.omni.pricing.domain;

import com.omni.pricing.entity.PrcRuleLinkage;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 多航段拆分与 Add-on 联运绑定工具（支持 1/2/3 航段组合）。
 *
 * @author Omni-Stack Team
 */
public final class FlightSegmentSplitter {

    private FlightSegmentSplitter() {
    }

    /** 航段节点 */
    public record LegSpec(String origin, String dest, int distanceWeight, boolean addon, BigDecimal linkageDiscount) {
    }

    /** 拆分结果：主航段 + 前后 Add-on 航段列表 */
    public record SplitPlan(LegSpec mainLeg, List<LegSpec> addonLegs) {
    }

    /**
     * 对 1/2/3 段航程识别主干线与 Add-on 联运支线（优先命中 {@link PrcRuleLinkage}，否则取里程权重最大为主段）。
     */
    public static SplitPlan split(String origin, String dest, List<LegSpec> rawLegs, List<PrcRuleLinkage> linkageRules) {
        if (rawLegs == null || rawLegs.size() <= 1) {
            LegSpec single = (rawLegs != null && !rawLegs.isEmpty())
                    ? rawLegs.getFirst()
                    : new LegSpec(upper(origin), upper(dest), 1, false, BigDecimal.ONE);
            return new SplitPlan(single, List.of());
        }

        // 先尝试按多线联动规则识别主航段与 Add-on 航段
        if (linkageRules != null && !linkageRules.isEmpty()) {
            for (PrcRuleLinkage rule : linkageRules) {
                if (!"ACTIVE".equalsIgnoreCase(rule.getStatus())) {
                    continue;
                }
                LegSpec matchedMain = null;
                List<LegSpec> matchedAddons = new ArrayList<>();
                for (LegSpec leg : rawLegs) {
                    if (eq(leg.origin(), rule.getMainOrigin()) && eq(leg.dest(), rule.getMainDest())) {
                        matchedMain = new LegSpec(upper(leg.origin()), upper(leg.dest()), leg.distanceWeight(), false, BigDecimal.ONE);
                    } else if (eq(leg.origin(), rule.getAddonOrigin()) && eq(leg.dest(), rule.getAddonDest())) {
                        BigDecimal disc = rule.getDiscountRate() != null ? rule.getDiscountRate() : BigDecimal.ONE;
                        matchedAddons.add(new LegSpec(upper(leg.origin()), upper(leg.dest()), leg.distanceWeight(), true, disc));
                    } else {
                        matchedAddons.add(new LegSpec(upper(leg.origin()), upper(leg.dest()), leg.distanceWeight(), true, BigDecimal.ONE));
                    }
                }
                if (matchedMain != null) {
                    return new SplitPlan(matchedMain, matchedAddons);
                }
            }
        }

        // 默认取里程权重最大者为主干线，其余为 Add-on
        int mainIdx = 0;
        for (int i = 1; i < rawLegs.size(); i++) {
            if (rawLegs.get(i).distanceWeight() > rawLegs.get(mainIdx).distanceWeight()) {
                mainIdx = i;
            }
        }
        LegSpec main = new LegSpec(upper(rawLegs.get(mainIdx).origin()), upper(rawLegs.get(mainIdx).dest()),
                rawLegs.get(mainIdx).distanceWeight(), false, BigDecimal.ONE);
        List<LegSpec> addons = new ArrayList<>();
        for (int i = 0; i < rawLegs.size(); i++) {
            if (i != mainIdx) {
                LegSpec l = rawLegs.get(i);
                addons.add(new LegSpec(upper(l.origin()), upper(l.dest()), l.distanceWeight(), true, BigDecimal.ONE));
            }
        }
        return new SplitPlan(main, addons);
    }

    private static boolean eq(String a, String b) {
        return StringUtils.hasText(a) && StringUtils.hasText(b) && a.trim().equalsIgnoreCase(b.trim());
    }

    private static String upper(String v) {
        return v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    }
}
