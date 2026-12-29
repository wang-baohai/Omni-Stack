package com.omni.pricing.client;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

/**
 * 运价服务调用内部微服务（如 omni-workflow）的 Feign 认证头配置。
 *
 * @author Omni-Stack Team
 */
public class PricingInternalFeignConfig {

    @Value("${omni.internal.api.token:}")
    private String internalApiToken;

    /** 自动注入 X-Internal-Token 请求头 */
    @Bean
    public RequestInterceptor pricingInternalTokenInterceptor() {
        return template -> {
            if (StringUtils.hasText(internalApiToken)) {
                template.header("X-Internal-Token", internalApiToken);
            }
        };
    }
}
