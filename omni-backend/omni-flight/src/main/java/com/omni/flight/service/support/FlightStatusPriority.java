package com.omni.flight.service.support;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;

/**
 * 航班 8 态运行状态优先级归并工具。
 * <p>
 * 优先级（数字越小越高）：
 * {@code CANCEL(1) > RETURNED(2) > DIVERTED(3) > WARNING(4) > DELAYED(5) > NORMAL(6) > ARRIVED(7) > DEPARTED(8)}。
 * 整航班状态 {@code wholeStatus} 对起飞/到达态截断归并至 {@code NORMAL}。
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class FlightStatusPriority {

    private static final Map<String, Integer> PRIORITY = Map.of(
            "CANCEL", 1,
            "RETURNED", 2,
            "DIVERTED", 3,
            "WARNING", 4,
            "DELAYED", 5,
            "NORMAL", 6,
            "ARRIVED", 7,
            "DEPARTED", 8
    );

    private FlightStatusPriority() {
    }

    /**
     * 返回状态优先级数值（未识别状态按 NORMAL=6 处理）。
     *
     * @param status 航班状态
     * @return 优先级数值
     */
    public static int rank(String status) {
        if (status == null) {
            return 6;
        }
        return PRIORITY.getOrDefault(status.trim().toUpperCase(Locale.ROOT), 6);
    }

    /**
     * 归并多物理航段状态为整航班 {@code wholeStatus}（截断 DEPARTED/ARRIVED 至 NORMAL）。
     *
     * @param statuses 各物理航段状态集合
     * @return 整航班归并状态
     */
    public static String mergeWholeFlightStatus(Collection<String> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return "NORMAL";
        }
        String best = null;
        int bestRank = Integer.MAX_VALUE;
        for (String status : statuses) {
            if (status == null) {
                continue;
            }
            String norm = status.trim().toUpperCase(Locale.ROOT);
            int r = rank(norm);
            if (r < bestRank) {
                bestRank = r;
                best = norm;
            }
        }
        if (best == null || "DEPARTED".equals(best) || "ARRIVED".equals(best)) {
            return "NORMAL";
        }
        return best;
    }

    /**
     * 校验 8 态状态流转合法性：
     * <ul>
     *   <li>{@code ARRIVED} 终态不可回退；</li>
     *   <li>{@code DEPARTED} 仅允许推进至 {@code ARRIVED} / {@code DIVERTED} / {@code RETURNED}；</li>
     *   <li>{@code CANCEL} 允许上游/人工显式恢复为 {@code NORMAL}（记录 RECOVER 变更码），禁止直接跳转其他状态。</li>
     * </ul>
     *
     * @param currentStatus 当前状态
     * @param targetStatus  目标状态
     * @return 合法返回 true
     */
    public static boolean isTransitionAllowed(String currentStatus, String targetStatus) {
        if (currentStatus == null || targetStatus == null) {
            return false;
        }
        String curr = currentStatus.trim().toUpperCase(Locale.ROOT);
        String next = targetStatus.trim().toUpperCase(Locale.ROOT);
        if (curr.equals(next)) {
            return true;
        }
        if ("ARRIVED".equals(curr)) {
            return false;
        }
        if ("DEPARTED".equals(curr)) {
            return "ARRIVED".equals(next) || "DIVERTED".equals(next) || "RETURNED".equals(next);
        }
        if ("CANCEL".equals(curr)) {
            return "NORMAL".equals(next);
        }
        return PRIORITY.containsKey(next);
    }
}
