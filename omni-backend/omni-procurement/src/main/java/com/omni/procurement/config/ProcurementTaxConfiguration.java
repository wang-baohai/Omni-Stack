package com.omni.procurement.config;

import com.omni.common.service.finance.ApprovedTaxProjection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.function.Consumer;

/** 接收财务发布的采购税务配置。 */
@Configuration(proxyBeanMethods = false)
public class ProcurementTaxConfiguration {
    /** 采购自有 Schema 的税务配置投影。 */
    @Bean
    public ApprovedTaxProjection procurementTaxProjection(JdbcTemplate jdbc, ObjectMapper json) {
        return new ApprovedTaxProjection("PURCHASE", jdbc, json);
    }

    /** 消费财务已核准的配置版本。 */
    @Bean
    public Consumer<Message<Map<String, Object>>> procurementTaxConfigurationFunction(ApprovedTaxProjection projection) {
        return message -> projection.receive(message.getPayload());
    }
}
