package com.omni.finance.config;

import com.omni.finance.mapper.FinStocktakePendingMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.List;

/** 按方向和配置币种观测未处置的盘点差异。 */
@Configuration(proxyBeanMethods = false)
public class StocktakeObservabilityConfig {

    /** 指标只带固定方向和币种，租户和单据来源留在受控业务查询。 */
    @Bean
    public MeterBinder stocktakePendingMetrics(FinStocktakePendingMapper pending,
            @Value("${omni.finance.stocktake-observation-currencies:CNY}") String currencyConfig) {
        List<String> currencies = Arrays.stream(currencyConfig.split(",")).map(String::trim)
                .filter(code -> code.matches("[A-Z]{3}")).distinct().toList();
        return registry -> {
            for (String direction : List.of("GAIN", "LOSS")) {
                Gauge.builder("omni.finance.stocktake.pending.items", pending, mapper -> mapper.countPending(direction))
                        .tag("direction", direction).register(registry);
                for (String currency : currencies) {
                    Gauge.builder("omni.finance.stocktake.pending.amount", pending,
                                    mapper -> mapper.totalPending(direction, currency).doubleValue())
                            .tag("direction", direction).tag("currency", currency).register(registry);
                }
            }
        };
    }
}
