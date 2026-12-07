package com.omni.finance.service.impl;

import io.micrometer.core.instrument.Metrics;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Locale;

/** 仅统计已提交的供应商付款状态变更。 */
final class SupplierPaymentMetrics {

    private SupplierPaymentMetrics() {
    }

    static void recordAfterCommit(String state) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                Metrics.counter("omni.finance.supplier.payment.transitions",
                        "state", state.toLowerCase(Locale.ROOT)).increment();
            }
        });
    }
}
