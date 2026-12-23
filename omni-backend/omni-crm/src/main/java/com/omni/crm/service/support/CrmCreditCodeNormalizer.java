package com.omni.crm.service.support;

import java.util.Locale;

/**
 * CRM 统一社会信用代码规范化工具。
 * <p>入库、判重与事件载荷必须使用同一规范化结果，避免同一主体因空格或大小写差异重复建档。</p>
 *
 * @author Omni-Stack Team
 */
public final class CrmCreditCodeNormalizer {

    /** 工具类禁止实例化。 */
    private CrmCreditCodeNormalizer() {
    }

    /**
     * 规范化信用代码：去除全部空白字符并转为大写。
     *
     * @param creditCode 原始信用代码
     * @return 规范化结果；空白输入返回 {@code null}，避免空串占用租户唯一键
     */
    public static String normalize(String creditCode) {
        if (creditCode == null || creditCode.isBlank()) {
            return null;
        }
        return creditCode.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }
}
