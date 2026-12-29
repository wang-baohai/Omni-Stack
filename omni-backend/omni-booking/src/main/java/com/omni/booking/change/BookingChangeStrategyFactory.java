package com.omni.booking.change;

import com.omni.common.core.result.BusinessException;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 订舱变更四策略路由工厂（以新换旧替代单体 switch 分支）。
 *
 * @author Omni-Stack Team
 */
@Component
public class BookingChangeStrategyFactory {

    private final Map<String, BookingChangeStrategy> strategyMap = new HashMap<>();

    public BookingChangeStrategyFactory(List<BookingChangeStrategy> strategies) {
        if (strategies != null) {
            for (BookingChangeStrategy s : strategies) {
                strategyMap.put(s.changeType(), s);
            }
        }
    }

    /** 按变更类型获取策略实现 */
    public BookingChangeStrategy require(String changeType) {
        BookingChangeStrategy s = strategyMap.get(changeType);
        if (s == null) {
            throw new BusinessException(400, "不支持的订舱变更类型: " + changeType);
        }
        return s;
    }
}
