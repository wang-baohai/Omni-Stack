package com.omni.sales.config;

import com.omni.common.service.finance.ApprovedTaxProjection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.function.Consumer;

/** 接收财务发布的销售税务配置。 */
@Configuration(proxyBeanMethods = false)
public class SalesTaxConfiguration {
    /** 销售自有 Schema 的税务配置投影。 */
    @Bean
    public ApprovedTaxProjection salesTaxProjection(JdbcTemplate jdbc, ObjectMapper json) {
        return new ApprovedTaxProjection("SALE", jdbc, json);
    }

    /** 消费财务已核准的配置版本。 */
    @Bean
    public Consumer<Message<Map<String, Object>>> salesTaxConfigurationFunction(ApprovedTaxProjection projection) {
        return message -> projection.receive(message.getPayload());
    }
}
