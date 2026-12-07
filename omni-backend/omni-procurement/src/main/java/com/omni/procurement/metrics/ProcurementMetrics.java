package com.omni.procurement.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 采购模块低基数业务指标。
 */
public final class ProcurementMetrics {

    private static final Map<String, Counter> WORKFLOW_RETRY_COUNTERS = new ConcurrentHashMap<>();

    /** 仓储收货和质检提交后可观测的行状态。 */
    public enum ReceiptQualityStatus {
        PENDING, RELEASED, REJECTED
    }

    /** 独立质检因收货人与质检人校验被拒绝的原因。 */
    public enum ReceiptQualityDenial {
        ACTOR_UNVERIFIED, SAME_ACTOR
    }

    /** 采购退货完成库存回执后的业务去向。 */
    public enum ReturnDisposition {
        REFUND, OPEN_REPLACEMENT, CLOSED_REPLACEMENT
    }

    private ProcurementMetrics() {
    }

    /**
     * 记录请购 Workflow 启动重试结果。
     *
     * @param result success/failure
     */
    public static void recordWorkflowStartRetry(String result) {
        WORKFLOW_RETRY_COUNTERS.computeIfAbsent(result,
                        key -> Counter.builder("omni.procurement.workflow.start.retries")
                                .description("Procurement Workflow start retry outcomes")
                                .tag("result", key)
                                .register(Metrics.globalRegistry))
                .increment();
    }

    /**
     * 事务提交后累计发生状态变化的质检行，回滚时不计数。
     *
     * @param status 质检行状态
     * @param count 已更新的行数
     */
    public static void recordReceiptQualityAfterCommit(ReceiptQualityStatus status, int count) {
        if (count == 0) {
            return;
        }
        afterCommit(() -> Metrics.counter("omni.procurement.receipt.quality.lines",
                "status", status.name().toLowerCase(Locale.ROOT)).increment(count));
    }

    /**
     * 同一退货首次确认提交后累计一次分流结果。
     *
     * @param disposition 退货去向
     */
    public static void recordReturnAfterCommit(ReturnDisposition disposition) {
        afterCommit(() -> Metrics.counter("omni.procurement.purchase.returns",
                "disposition", disposition.name().toLowerCase(Locale.ROOT)).increment());
    }

    private static void afterCommit(Runnable record) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                record.run();
            }
        });
    }

    /**
     * 累计因收货人身份校验而被拒绝的质检尝试。
     *
     * @param result 拒绝原因
     */
    public static void recordReceiptQualityDenial(ReceiptQualityDenial result) {
        Metrics.counter("omni.procurement.receipt.quality.denials",
                "result", result.name().toLowerCase(Locale.ROOT)).increment();
    }
}
