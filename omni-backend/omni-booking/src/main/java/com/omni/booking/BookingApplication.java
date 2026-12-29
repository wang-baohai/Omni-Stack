package com.omni.booking;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 航空货运舱控、订舱与装机计划微服务启动类。
 *
 * @author Omni-Stack Team
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.omni.booking.client")
@MapperScan("com.omni.booking.mapper")
@ConfigurationPropertiesScan("com.omni.booking.config")
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class BookingApplication {

    /**
     * 启动订舱微服务。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(BookingApplication.class, args);
    }
}
