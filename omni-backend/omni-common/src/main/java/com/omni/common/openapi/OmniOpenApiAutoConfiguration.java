package com.omni.common.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.Map;

/**
 * 条件化 OpenAPI 3.0 自动配置（WP-H04-S01）。
 * <p>
 * 仅当 classpath 存在 {@link OpenAPI} 且显式配置 {@code omni.openapi.enabled=true} 时激活，
 * 统一规范日期时间格式（{@code yyyy-MM-dd HH:mm:ss}）与十进制字符串金额约定。</p>
 */
@AutoConfiguration
@ConditionalOnClass({OpenAPI.class, OpenApiCustomizer.class})
@ConditionalOnProperty(prefix = "omni.openapi", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(OmniOpenApiProperties.class)
public class OmniOpenApiAutoConfiguration {

    /**
     * 注册默认 OpenAPI 元信息与 Bearer/租户头安全方案声明。
     *
     * @param properties 配置属性
     * @return OpenAPI 实例
     */
    @Bean
    @ConditionalOnMissingBean
    public OpenAPI omniOpenAPI(OmniOpenApiProperties properties) {
        return new OpenAPI()
                .info(new Info()
                        .title(properties.getTitle())
                        .version(properties.getVersion())
                        .description("Omni-Stack 统一接口契约（常规接口返回 R<T>/R<PageResult<T>>，日期格式 yyyy-MM-dd HH:mm:ss，金额采用十进制字符串）。"))
                .components(new Components()
                        .addSecuritySchemes("BearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT"))
                        .addSecuritySchemes("TenantHeader", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-Tenant-Id")));
    }

    /**
     * 统一规范 Schema 中的日期时间示例格式。
     *
     * @return OpenApiCustomizer
     */
    @Bean
    public OpenApiCustomizer omniDateTimeFormatCustomizer() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            for (Map.Entry<String, Schema> entry : openApi.getComponents().getSchemas().entrySet()) {
                Schema<?> schema = entry.getValue();
                if (schema == null || schema.getProperties() == null) {
                    continue;
                }
                for (Object propObj : schema.getProperties().values()) {
                    if (propObj instanceof Schema<?> prop && "date-time".equals(prop.getFormat())) {
                        prop.setExample("2026-12-30 12:00:00");
                    }
                }
            }
        };
    }
}
