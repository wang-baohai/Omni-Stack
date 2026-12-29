package com.omni.flight;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 航空货运运力与航班动态微服务启动类。
 *
 * @author Omni-Stack Team
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.omni.flight.client")
@MapperScan("com.omni.flight.mapper")
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class FlightApplication {

    /**
     * 启动运力与航班动态服务。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(FlightApplication.class, args);
    }
}
