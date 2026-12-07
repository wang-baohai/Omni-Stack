package com.omni.procurement;

import com.omni.common.service.erp.OrderOpeningStore;
import com.omni.common.service.internal.ProjectOrderAccess;
import com.omni.common.service.internal.ProjectOrderClient;
import com.omni.procurement.client.AuthInternalClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Import;

/**
 * 采购管理微服务启动类。
 *
 * @author Omni-Stack Team
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackageClasses = {AuthInternalClient.class, ProjectOrderClient.class})
@Import({ProjectOrderAccess.class, OrderOpeningStore.class})
@MapperScan("com.omni.procurement.mapper")
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ProcurementApplication {

    /**
     * 启动采购管理微服务。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(ProcurementApplication.class, args);
    }
}
