package com.omni.booking.validation;

import java.util.function.Predicate;

/**
 * 订舱校验链标准跳过规则枚举（替代松散匿名 Predicate）。
 *
 * @author Omni-Stack Team
 */
public enum SkipRule implements Predicate<BookingValidationHandler> {

    /** 不跳过任何校验 */
    NONE {
        @Override
        public boolean test(BookingValidationHandler handler) {
            return false;
        }
    },

    /** 仅跳过时间相关校验（航班是否起飞 / 48h 窗口） */
    TIME_RELATED {
        @Override
        public boolean test(BookingValidationHandler handler) {
            return handler instanceof TimeRelatedValidation;
        }
    },

    /** 仅跳过权限相关校验（始发站/航线管辖权限） */
    PERMISSION_RELATED {
        @Override
        public boolean test(BookingValidationHandler handler) {
            return handler instanceof PermissionRelatedValidation;
        }
    },

    /** 同时跳过时间与权限相关校验（工作流审批回调使用，中转衔接/BUP/禁运/RFS 永不跳过） */
    ALL_TIME_AND_PERMISSION {
        @Override
        public boolean test(BookingValidationHandler handler) {
            return handler instanceof TimeRelatedValidation || handler instanceof PermissionRelatedValidation;
        }
    }
}
