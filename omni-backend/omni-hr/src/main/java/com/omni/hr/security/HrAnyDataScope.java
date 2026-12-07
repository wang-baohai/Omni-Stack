package com.omni.hr.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明多权限入口按优先级解析的数据范围权限码列表。
 *
 * @author Omni-Stack Team
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface HrAnyDataScope {

    /**
     * 按从宽到窄顺序排列的候选权限码，运行时取当前用户具备的首个权限码向 Auth 解析数据范围。
     *
     * @return 候选权限码数组
     */
    String[] value();
}
