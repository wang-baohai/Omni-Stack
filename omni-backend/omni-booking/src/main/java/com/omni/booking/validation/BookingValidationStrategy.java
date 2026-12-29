package com.omni.booking.validation;

import java.util.List;

/**
 * 订舱校验策略接口：按场景声明有序原子校验 Handler 链。
 *
 * @author Omni-Stack Team
 */
public interface BookingValidationStrategy {

    /** 返回策略对应的校验场景 */
    ValidationScenario scenario();

    /** 返回固定顺序的原子校验器链 */
    List<BookingValidationHandler> handlers();
}
