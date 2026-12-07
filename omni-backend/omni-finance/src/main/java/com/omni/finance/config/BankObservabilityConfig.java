package com.omni.finance.config;

import com.omni.finance.mapper.FinBankBatchMapper;
import com.omni.finance.mapper.FinBankLineMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 银行未达和冲突积压的聚合指标。 */
@Configuration(proxyBeanMethods = false)
public class BankObservabilityConfig {

    /** 仅使用固定结果标签，账户和流水标识保留在业务查询中。 */
    @Bean
    public MeterBinder bankPendingMetrics(FinBankLineMapper lines, FinBankBatchMapper batches) {
        return registry -> {
            Gauge.builder("omni.finance.bank.reconciliation.pending", lines, mapper -> mapper.countByStatus("UNMATCHED"))
                    .tag("status", "unmatched").register(registry);
            Gauge.builder("omni.finance.bank.reconciliation.pending", batches,
                            mapper -> mapper.countUnresolved() + lines.countByStatus("DIFFERENCE"))
                    .tag("status", "difference").register(registry);
        };
    }
}
