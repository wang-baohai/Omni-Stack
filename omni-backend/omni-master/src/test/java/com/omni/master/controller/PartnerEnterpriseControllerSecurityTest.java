package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 企业级客商控制器安全契约单测：所有端点必须声明权限码，写端点必须带操作日志。
 */
class PartnerEnterpriseControllerSecurityTest {

    private static final List<Class<?>> CONTROLLERS = List.of(
            PartnerController.class,
            PartnerLegalEntityController.class,
            PartnerProfileController.class,
            PartnerGroupController.class);

    /** 所有映射端点必须声明 {@code master:} 资源权限码。 */
    @Test
    void everyEndpointRequiresPreAuthorize() {
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!isMapped(method)) {
                    continue;
                }
                PreAuthorize preAuthorize = method.getAnnotation(PreAuthorize.class);
                assertThat(preAuthorize)
                        .as("%s.%s 缺少 @PreAuthorize", controller.getSimpleName(), method.getName())
                        .isNotNull();
                assertThat(preAuthorize.value())
                        .as("%s.%s 权限码格式", controller.getSimpleName(), method.getName())
                        .startsWith("hasAuthority('master:");
            }
        }
    }

    /** 写端点必须同时声明 {@code @OperLog}。 */
    @Test
    void everyWriteEndpointRequiresOperLog() {
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!isWriteMapping(method)) {
                    continue;
                }
                assertThat(method.getAnnotation(OperLog.class))
                        .as("%s.%s 写端点缺少 @OperLog", controller.getSimpleName(), method.getName())
                        .isNotNull();
            }
        }
    }

    /** 内部绑定契约端点必须通过双重 tenantId 校验并接受角色白名单校验。 */
    @Test
    void internalBindingEndpointDeclaresTenantAndRoleValidation() throws Exception {
        Method method = InternalMasterDataController.class.getMethod("partnerLegalEntityBinding",
                Long.class, Long.class, Long.class, String.class, String.class);

        assertThat(method.getParameters()[1].isAnnotationPresent(
                jakarta.validation.constraints.Positive.class)).isTrue();
        assertThat(method.getParameters()[4].isAnnotationPresent(
                jakarta.validation.constraints.Pattern.class)).isTrue();
    }

    private boolean isMapped(Method method) {
        return method.isAnnotationPresent(GetMapping.class)
                || method.isAnnotationPresent(PostMapping.class)
                || method.isAnnotationPresent(PutMapping.class)
                || method.isAnnotationPresent(DeleteMapping.class);
    }

    private boolean isWriteMapping(Method method) {
        return method.isAnnotationPresent(PostMapping.class)
                || method.isAnnotationPresent(PutMapping.class)
                || method.isAnnotationPresent(DeleteMapping.class);
    }
}
