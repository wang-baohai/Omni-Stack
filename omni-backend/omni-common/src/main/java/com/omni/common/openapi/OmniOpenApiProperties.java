package com.omni.common.openapi;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Omni-Stack OpenAPI 3.0 契约导出配置属性（WP-H04-S01）。
 * <p>
 * 默认关闭（{@code enabled = false}），生产运行与 Gateway 公开路由不暴露 API 文档端点。</p>
 */
@ConfigurationProperties(prefix = "omni.openapi")
public class OmniOpenApiProperties {

    /** 是否启用 OpenAPI 3.0 契约端点（默认 false）。 */
    private boolean enabled = false;

    /** 服务文档标题。 */
    private String title = "Omni-Stack Service API";

    /** 契约版本号。 */
    private String version = "1.0.0";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }
}
