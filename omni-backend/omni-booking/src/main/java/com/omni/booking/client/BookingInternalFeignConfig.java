package com.omni.booking.client;

import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;

/**
 * 订舱服务跨微服务内部 Feign 认证头配置（仅由 {@code @FeignClient(configuration = ...)} 引用）。
 *
 * @author Omni-Stack Team
 */
public class BookingInternalFeignConfig {

    /**
     * 注入服务间共享内部令牌 {@code X-Internal-Token}。
     *
     * @param properties 服务安全属性
     * @param factory    内部请求头工厂
     * @return Feign 请求拦截器
     */
    @Bean
    public RequestInterceptor bookingInternalTokenInterceptor(
            ServiceIdentityProperties properties,
            InternalFeignHeadersFactory factory) {
        return factory.create(properties.getInternalApi().getToken());
    }
}
