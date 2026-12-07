package com.omni.common.core.workflow;

import com.omni.common.core.result.BusinessException;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/** HR 已批准的实发金额及其批次来源。交接范围为批次汇总。 */
public record ApprovedPayrollNet(String amount, String approvalRef, String contentSha256) implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    private static final Pattern MONEY = Pattern.compile("[0-9]{1,17}(?:\\.[0-9]{1,2})?");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    /** 校验受控依据与金额精度，返回与工资计提范围一致的本位币金额。 */
    public BigDecimal checkedAmount(BigDecimal accrued) {
        if (approvalRef == null || approvalRef.isBlank() || approvalRef.length() > 128
                || contentSha256 == null || !DIGEST.matcher(contentSha256).matches()) {
            throw new BusinessException(400, "工资实发汇总需要批准依据和原批次摘要");
        }
        return withinAccrued(amount, accrued);
    }

    /** 工资实发额由批准的输入明确给出，允许零并受工资计提额上限约束。 */
    public static BigDecimal withinAccrued(String value, BigDecimal accrued) {
        if (value == null || !MONEY.matcher(value).matches()) {
            throw new BusinessException(400, "工资实发金额须为非负且最多两位小数的十进制金额");
        }
        BigDecimal net = new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
        if (net.compareTo(accrued) > 0) {
            throw new BusinessException(409, "批准实发金额不能超过同一批次的工资计提额");
        }
        return net;
    }
}
