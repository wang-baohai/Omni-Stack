package com.omni.booking.validation;

import java.util.function.Predicate;

/**
 * 校验链精准跳过规则集合（仅允许跳过标记接口对应的 Handler，业务硬约束永不跳过）。
 *
 * @author Omni-Stack Team
 */
public final class ValidationSkips {

    private ValidationSkips() {
    }

    /** 跳过所有时间窗口相关校验 */
    public static final Predicate<BookingValidationHandler> TIME_RELATED =
            h -> h instanceof TimeRelatedValidation;

    /** 跳过所有权限相关校验 */
    public static final Predicate<BookingValidationHandler> PERMISSION_RELATED =
            h -> h instanceof PermissionRelatedValidation;

    /** 跳过时间窗口与权限校验（工作流审批通过回调标准配置） */
    public static final Predicate<BookingValidationHandler> TIME_AND_PERMISSION =
            TIME_RELATED.or(PERMISSION_RELATED);
}
