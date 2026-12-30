package com.omni.common.archunit;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 微服务 ArchUnit 架构守卫校验配置项。
 * <p>
 * 按服务角色声明允许的协议例外（如网关响应式栈、工作流引擎、公开认证接口、行所有权接口），
 * 确保不同类型服务均受精准护栏保护，且无需放宽全局规则。</p>
 */
public final class ServiceArchOptions {

    private final boolean reactiveGateway;
    private final boolean workflowService;
    private final boolean authService;
    private final boolean checkControllerReturnR;
    private final boolean checkWritePreAuthorize;
    private final Set<String> publicOrRowOwnedControllers;

    private ServiceArchOptions(Builder builder) {
        this.reactiveGateway = builder.reactiveGateway;
        this.workflowService = builder.workflowService;
        this.authService = builder.authService;
        this.checkControllerReturnR = builder.checkControllerReturnR;
        this.checkWritePreAuthorize = builder.checkWritePreAuthorize;
        this.publicOrRowOwnedControllers = Collections.unmodifiableSet(new LinkedHashSet<>(builder.publicOrRowOwnedControllers));
    }

    /**
     * 创建默认 Servlet 业务微服务配置（适用于大多数业务域）。
     *
     * @return 构建器
     */
    public static Builder servletService() {
        return new Builder();
    }

    public boolean isReactiveGateway() {
        return reactiveGateway;
    }

    public boolean isWorkflowService() {
        return workflowService;
    }

    public boolean isAuthService() {
        return authService;
    }

    public boolean isCheckControllerReturnR() {
        return checkControllerReturnR;
    }

    public boolean isCheckWritePreAuthorize() {
        return checkWritePreAuthorize;
    }

    public Set<String> getPublicOrRowOwnedControllers() {
        return publicOrRowOwnedControllers;
    }

    /**
     * {@link ServiceArchOptions} 构建器。
     */
    public static final class Builder {

        private boolean reactiveGateway;
        private boolean workflowService;
        private boolean authService;
        private boolean checkControllerReturnR = true;
        private boolean checkWritePreAuthorize = true;
        private final Set<String> publicOrRowOwnedControllers = new LinkedHashSet<>();

        private Builder() {
        }

        public Builder reactiveGateway(boolean value) {
            this.reactiveGateway = value;
            return this;
        }

        public Builder workflowService(boolean value) {
            this.workflowService = value;
            return this;
        }

        public Builder authService(boolean value) {
            this.authService = value;
            return this;
        }

        public Builder checkControllerReturnR(boolean value) {
            this.checkControllerReturnR = value;
            return this;
        }

        public Builder checkWritePreAuthorize(boolean value) {
            this.checkWritePreAuthorize = value;
            return this;
        }

        public Builder allowPublicOrRowOwnedController(String simpleName) {
            this.publicOrRowOwnedControllers.add(simpleName);
            return this;
        }

        public ServiceArchOptions build() {
            return new ServiceArchOptions(this);
        }
    }
}
