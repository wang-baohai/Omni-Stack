package com.omni.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 5 类累计键单一事实源与多段订舱分组工具。
 * <p>
 * 规则：
 * <ul>
 *     <li>收口 5 类累计键（{@code DBLJ}/{@code BJBC}/{@code DBSY_SCALE}/{@code DXLD}/{@code JT}），
 *         其中 {@code DXLD} 直接取 {@code agentSixCode}，杜绝写入与算价查询键不一致；</li>
 *     <li>多段订舱按 {@code (fltId, policyType)} 分组取首段，确保同航班闭口（{@code BLBK}）与开口（{@code BLKK}/优选）共存互不过滤；</li>
 *     <li>同一订舱下多票共享 ULD 计费重量采用 {@link BigDecimal#max(BigDecimal)}（严禁 {@code add} 重复叠加）。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class AddUpUtil {

    private AddUpUtil() {
    }

    /** 多段订舱分组键 */
    public record FlightPolicyGroupKey(String fltId, String policyType) {
    }

    /** 订舱航段输入 */
    public record BookingLegRef(
            String fltId,
            String policyType,
            String awbNo,
            String uldNo,
            BigDecimal weight,
            int legSeq) {
    }

    /** 构建 5 类统一累计键 */
    public static String buildAddUpKey(String addUpType, String fltId, String agreementNo,
                                       String agentSixCode, String origin, String dest, String uldType) {
        String type = norm(addUpType);
        return switch (type) {
            case "DBLJ" -> "DBLJ|" + norm(fltId) + "|" + norm(agentSixCode) + "|" + norm(uldType);
            case "BJBC", "BJ", "BC" -> "BJBC|" + norm(fltId) + "|" + norm(agreementNo);
            case "DBSY_SCALE", "DBSY" -> "DBSY_SCALE|" + norm(fltId) + "|" + norm(agentSixCode) + "|" + norm(origin) + "-" + norm(dest);
            case "DXLD" -> "DXLD|" + norm(agentSixCode) + "|" + norm(origin) + "-" + norm(dest);
            case "JT", "JTLJ" -> "JT|" + norm(agreementNo) + "|" + norm(agentSixCode);
            default -> type + "|" + norm(fltId) + "|" + norm(agentSixCode);
        };
    }

    /**
     * 按 {@code (fltId, policyType)} 分组取首段：同航班不同政策类型各自保留，不相互过滤。
     */
    public static Map<FlightPolicyGroupKey, BookingLegRef> groupFirstLegByFlightAndPolicy(List<BookingLegRef> legs) {
        Map<FlightPolicyGroupKey, BookingLegRef> result = new LinkedHashMap<>();
        if (legs == null || legs.isEmpty()) {
            return result;
        }
        for (BookingLegRef leg : legs) {
            FlightPolicyGroupKey key = new FlightPolicyGroupKey(norm(leg.fltId()), norm(leg.policyType()));
            BookingLegRef existing = result.get(key);
            if (existing == null || leg.legSeq() < existing.legSeq()) {
                result.put(key, leg);
            }
        }
        return result;
    }

    /**
     * 共享 ULD 计费重聚合作法：同 {@code uldNo} 下多票取 {@code BigDecimal::max}，不同 ULD 之间求和。
     */
    public static BigDecimal aggregateSharedUldWeight(List<BookingLegRef> legs) {
        if (legs == null || legs.isEmpty()) {
            return BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP);
        }
        Map<String, BigDecimal> maxByUld = new LinkedHashMap<>();
        BigDecimal bulkTotal = BigDecimal.ZERO;
        for (BookingLegRef leg : legs) {
            BigDecimal w = Objects.requireNonNullElse(leg.weight(), BigDecimal.ZERO);
            if (leg.uldNo() != null && !leg.uldNo().isBlank()) {
                String key = leg.uldNo().trim().toUpperCase(Locale.ROOT);
                maxByUld.merge(key, w, BigDecimal::max);
            } else {
                bulkTotal = bulkTotal.add(w);
            }
        }
        BigDecimal uldSum = maxByUld.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return bulkTotal.add(uldSum).setScale(3, RoundingMode.HALF_UP);
    }

    private static String norm(String v) {
        return v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    }
}
