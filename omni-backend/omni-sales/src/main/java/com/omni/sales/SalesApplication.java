package com.omni.sales;

import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.common.service.internal.ProjectOrderClient;
import com.omni.sales.client.MasterInternalClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Import;

/**
 * 销售服务微服务启动类。
 *
 * <p>由 @omni-stack/cli 0.6.1 生成，模板版本 1.5.1。</p>
 *
 * @author Omni-Stack Team
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackageClasses = {MasterInternalClient.class, ProjectOrderClient.class})
@Import({ProjectOrderAccess.class, OrderOpeningStore.class})
@MapperScan("com.omni.sales.mapper")
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class SalesApplication {

    /**
     * 启动微服务。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(SalesApplication.class, args);
    }
}
