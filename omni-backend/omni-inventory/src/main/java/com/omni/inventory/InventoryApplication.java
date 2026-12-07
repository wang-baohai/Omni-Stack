package com.omni.inventory;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 库存服务微服务启动类。
 *
 * <p>由 @omni-stack/cli 0.6.1 生成，模板版本 1.5.1。</p>
 *
 * @author Omni-Stack Team
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.omni.inventory.client")
@MapperScan("com.omni.inventory.mapper")
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class InventoryApplication {

    /**
     * 启动微服务。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(InventoryApplication.class, args);
    }
}
