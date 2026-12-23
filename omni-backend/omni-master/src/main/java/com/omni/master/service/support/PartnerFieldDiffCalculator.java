package com.omni.master.service.support;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 客商字段级结构化 Diff 计算器。
 *
 * @author Omni-Stack Team
 */
public final class PartnerFieldDiffCalculator {

    /** 工具类禁止实例化。 */
    private PartnerFieldDiffCalculator() {
    }

    /**
     * 计算结构化字段差异；仅比较 after 中显式提供的非空字段。
     *
     * @param before 变更前快照
     * @param after  变更后字段（值为 null 视为未提供）
     * @return 字段差异列表
     */
    public static List<FieldDiff> diff(Map<String, Object> before, Map<String, Object> after) {
        List<FieldDiff> diffs = new ArrayList<>();
        if (after == null) {
            return diffs;
        }
        for (Map.Entry<String, Object> entry : after.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            String oldValue = valueOf(before, entry.getKey());
            String newValue = valueOf(after, entry.getKey());
            if (!Objects.equals(oldValue, newValue)) {
                diffs.add(new FieldDiff(entry.getKey(), oldValue, newValue));
            }
        }
        return diffs;
    }

    /**
     * 提取差异字段名集合。
     *
     * @param diffs 字段差异列表
     * @return 字段名集合（保持顺序）
     */
    public static Set<String> changedFields(List<FieldDiff> diffs) {
        Set<String> fields = new LinkedHashSet<>();
        if (diffs != null) {
            diffs.forEach(diff -> fields.add(diff.field()));
        }
        return fields;
    }

    private static String valueOf(Map<String, Object> snapshot, String key) {
        if (snapshot == null) {
            return null;
        }
        Object value = snapshot.get(key);
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 字段差异。
     *
     * @param field    字段名
     * @param oldValue 旧值
     * @param newValue 新值
     */
    public record FieldDiff(String field, String oldValue, String newValue) {
    }
}
