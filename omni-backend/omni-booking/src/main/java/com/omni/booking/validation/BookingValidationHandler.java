package com.omni.booking.validation;

/**
 * 订舱原子校验处理器接口。
 *
 * @author Omni-Stack Team
 */
public interface BookingValidationHandler {

    /**
     * 执行单项校验；不通过时抛出 {@link com.omni.common.core.result.BusinessException}。
     *
     * @param context 校验上下文
     */
    void validate(BookingValidationContext context);
}
