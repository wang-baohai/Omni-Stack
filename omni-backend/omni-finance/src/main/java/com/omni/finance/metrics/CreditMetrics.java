package com.omni.finance.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 信控资金池领域指标（固定低基数标签，严禁携带客商 ID/资金池 ID）。
 *
 * @author Omni-Stack Team
 */
@Component
public class CreditMetrics {

    private final MeterRegistry registry;
    private final AtomicLong reconcileDiffCount = new AtomicLong(0);

    /**
     * 注册指标与零值基线。
     *
     * @param registry 指标注册表
     */
    public CreditMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (String action : new String[]{"precheck", "freeze", "unfreeze", "occupy", "reverse",
                "release", "recharge", "adjust", "freeze-toggle", "reconcile", "reset", "migrate"}) {
            for (String result : new String[]{"success", "rejected", "error"}) {
                registry.counter("omni_finance_credit_op_total", "action", action, "result", result);
            }
        }
        for (String level : new String[]{"L1", "L2", "L3"}) {
            registry.counter("omni_finance_credit_alert_total", "level", level);
        }
        registry.gauge("omni_finance_credit_reconcile_diff_count", reconcileDiffCount);
    }

    /**
     * 累计一次信控操作。
     *
     * @param action 动作
     * @param result 结果
     */
    public void operation(String action, String result) {
        registry.counter("omni_finance_credit_op_total", "action", action, "result", result).increment();
    }

    /**
     * 累计一次信控预警。
     *
     * @param level 预警级别 L1/L2/L3
     */
    public void alert(String level) {
        registry.counter("omni_finance_credit_alert_total", "level", level).increment();
    }

    /**
     * 记录最近一次对账巡检的差额资金池数量。
     *
     * @param diffCount 存在差额的资金池数
     */
    public void recordReconcileDiffs(long diffCount) {
        reconcileDiffCount.set(diffCount);
    }
}
