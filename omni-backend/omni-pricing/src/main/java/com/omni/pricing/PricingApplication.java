package com.omni.pricing;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 航空货运产品、运价、考核量与票证微服务启动类。
 *
 * @author Omni-Stack Team
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.omni.pricing.client")
@MapperScan("com.omni.pricing.mapper")
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PricingApplication {

    /**
     * 启动产品与运价服务。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(PricingApplication.class, args);
    }
}
