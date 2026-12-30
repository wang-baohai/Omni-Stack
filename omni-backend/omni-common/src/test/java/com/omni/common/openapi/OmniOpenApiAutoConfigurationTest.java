package com.omni.common.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 OpenAPI 自动配置默认关闭（生产零暴露），显式启用后正确注册契约 Bean（WP-H04-S01）。
 */
class OmniOpenApiAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OmniOpenApiAutoConfiguration.class));

    @Test
    void disabledByDefaultForProductionSafety() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(OpenAPI.class);
            assertThat(context).doesNotHaveBean(OpenApiCustomizer.class);
        });
    }

    @Test
    void registersOpenApiBeansWhenExplicitlyEnabled() {
        contextRunner
                .withPropertyValues(
                        "omni.openapi.enabled=true",
                        "omni.openapi.title=Omni Test API",
                        "omni.openapi.version=2.0.0")
                .run(context -> {
                    assertThat(context).hasSingleBean(OpenAPI.class);
                    assertThat(context).hasSingleBean(OpenApiCustomizer.class);
                    OpenAPI openApi = context.getBean(OpenAPI.class);
                    assertThat(openApi.getInfo().getTitle()).isEqualTo("Omni Test API");
                    assertThat(openApi.getInfo().getVersion()).isEqualTo("2.0.0");
                    assertThat(openApi.getComponents().getSecuritySchemes()).containsKeys("BearerAuth", "TenantHeader");
                });
    }
}
