package com.omni.pricing.domain;

import com.omni.common.core.result.BusinessException;
import org.springframework.util.StringUtils;

/**
 * IATA 8 位运单号 Mod7 校验器。
 * <p>
 * 规则：8 位纯数字，前 7 位整数对 7 取模必须等于第 8 位校验数字。
 * </p>
 *
 * @author Omni-Stack Team
 */
public final class AwbMod7Validator {

    private AwbMod7Validator() {
    }

    /**
     * 判断 8 位运单号是否符合 IATA Mod7 校验规则。
     *
     * @param awbNo 8 位运单号
     * @return {@code true} 表示合法
     */
    public static boolean isValid(String awbNo) {
        if (!StringUtils.hasText(awbNo)) {
            return false;
        }
        String trimmed = awbNo.trim();
        if (trimmed.length() != 8) {
            return false;
        }
        for (int i = 0; i < 8; i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return false;
            }
        }
        int serial7 = Integer.parseInt(trimmed.substring(0, 7));
        int checkDigit = Character.getNumericValue(trimmed.charAt(7));
        return (serial7 % 7) == checkDigit;
    }

    /**
     * 校验并返回 7 位票号整数；不合法时抛出 400 业务异常。
     *
     * @param awbNo 8 位运单号
     * @return 7 位票号整数
     */
    public static int requireValidSerial7(String awbNo) {
        if (!isValid(awbNo)) {
            throw new BusinessException(400, "运单号格式或 Mod7 校验位非法: " + awbNo);
        }
        return Integer.parseInt(awbNo.trim().substring(0, 7));
    }
}
