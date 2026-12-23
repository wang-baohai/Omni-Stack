package com.omni.master.security;

import com.omni.master.controller.PartnerController;
import com.omni.master.controller.PartnerGovernanceController;
import com.omni.master.controller.PartnerGroupController;
import com.omni.master.controller.PartnerPolicyController;
import com.omni.master.controller.PartnerPreflightController;
import com.omni.master.controller.PartnerProfileController;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客商主数据控制器跨租户与功能权限回归测试。
 * <p>所有客商相关端点均必须声明功能权限，且不得接受客户端传入的 tenantId 参数（租户只能来自服务端身份上下文），
 * 从而防止跨租户越权读取或写入。</p>
 */
class PartnerCrossTenantSecurityTest {

    /** 客商主数据与治理控制器集合。 */
    private static final List<Class<?>> CONTROLLERS = List.of(
            PartnerController.class, PartnerGovernanceController.class, PartnerPolicyController.class,
            PartnerGroupController.class, PartnerProfileController.class, PartnerPreflightController.class);

    /** 所有端点必须带 @PreAuthorize，且不允许客户端参数覆盖租户。 */
    @Test
    void allPartnerEndpointsShouldRequireAuthorityAndRejectClientTenantParameter() {
        int endpointCount = 0;
        for (Class<?> controller : CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                if (method.isSynthetic() || !isEndpoint(method)) {
                    continue;
                }
                endpointCount++;
                PreAuthorize guard = method.getAnnotation(PreAuthorize.class);
                assertThat(guard).as("%s#%s 缺少 @PreAuthorize", controller.getSimpleName(), method.getName())
                        .isNotNull();
                assertThat(guard.value()).as("%s#%s 权限表达式为空", controller.getSimpleName(), method.getName())
                        .contains("hasAuthority");
                for (Parameter parameter : method.getParameters()) {
                    assertThat(parameter.getName().toLowerCase(java.util.Locale.ROOT))
                            .as("%s#%s 不应接受客户端 tenantId 参数",
                                    controller.getSimpleName(), method.getName())
                            .isNotEqualTo("tenantid");
                }
            }
        }
        assertThat(endpointCount).isGreaterThan(20);
    }

    /** 控制器不得使用类级通配租户映射（所有路由必须显式声明）。 */
    @Test
    void controllersShouldDeclareExplicitPartnerRoutes() {
        for (Class<?> controller : CONTROLLERS) {
            RequestMapping mapping = controller.getAnnotation(RequestMapping.class);
            assertThat(mapping).as("%s 缺少 @RequestMapping", controller.getSimpleName()).isNotNull();
            assertThat(mapping.value()).isNotEmpty();
            assertThat(String.join(",", mapping.value())).contains("/api/master");
        }
    }

    private boolean isEndpoint(Method method) {
        return method.isAnnotationPresent(GetMapping.class) || method.isAnnotationPresent(PostMapping.class)
                || method.isAnnotationPresent(PutMapping.class) || method.isAnnotationPresent(DeleteMapping.class);
    }
}
