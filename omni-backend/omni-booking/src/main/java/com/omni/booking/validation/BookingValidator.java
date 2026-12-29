package com.omni.booking.validation;

import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.core.result.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 订舱统一校验引擎入口（支持 7 大策略路由、配置开关自动跳过与标准 SkipRule 精准跳过，首个失败即中断）。
 *
 * @author Omni-Stack Team
 */
@Component
public class BookingValidator {

    private final Map<ValidationScenario, BookingValidationStrategy> strategyMap =
            new EnumMap<>(ValidationScenario.class);
    private final BookingConfigFlagService configFlagService;

    /**
     * 兼容单测手动构造（无配置开关服务时按全执行处理）。
     */
    public BookingValidator(List<BookingValidationStrategy> strategies) {
        this(strategies, null);
    }

    /**
     * Spring 注入构造：装配全部校验策略与业务开关服务。
     */
    @Autowired
    public BookingValidator(List<BookingValidationStrategy> strategies,
                            BookingConfigFlagService configFlagService) {
        this.configFlagService = configFlagService;
        if (strategies != null) {
            for (BookingValidationStrategy s : strategies) {
                strategyMap.put(s.scenario(), s);
            }
        }
    }

    /** 按场景执行全量校验链 */
    public void validate(ValidationScenario scenario, BookingValidationContext context) {
        validate(scenario, context, null);
    }

    /**
     * 按场景执行校验链，支持传入精准跳过谓词（推荐使用 {@link SkipRule}）。
     *
     * @param scenario 校验场景
     * @param context  校验上下文
     * @param skipRule 跳过规则（为空时不跳过任何 Handler）
     */
    public void validate(ValidationScenario scenario,
                         BookingValidationContext context,
                         Predicate<BookingValidationHandler> skipRule) {
        BookingValidationStrategy strategy = strategyMap.get(scenario);
        if (strategy == null) {
            throw new BusinessException(500, "未注册订舱校验策略: " + scenario);
        }
        for (BookingValidationHandler handler : strategy.handlers()) {
            if (skipRule != null && skipRule.test(handler)) {
                continue;
            }
            if (shouldSkipByConfigFlag(handler)) {
                continue;
            }
            handler.validate(context);
        }
    }

    private boolean shouldSkipByConfigFlag(BookingValidationHandler handler) {
        if (!(handler instanceof ConfigFlagControlledValidation controlled) || configFlagService == null) {
            return false;
        }
        boolean enabled = configFlagService.isEnabled(controlled.getEnableKey());
        return controlled.skipWhenEnabled() ? enabled : !enabled;
    }
}
