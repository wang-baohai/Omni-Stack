package com.omni.common.service.internal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/** Procurement 与 Sales 共用的项目行归属查询契约。 */
@FeignClient(name = "omni-project", contextId = "projectOrderAccess",
        configuration = ProjectOrderClient.FeignSupport.class)
public interface ProjectOrderClient {

    /** 按受托用户核对项目成员范围、法人及状态。 */
    @GetMapping("/api/internal/project/order-access")
    R<Scope> orderAccess(@RequestHeader("X-Tenant-Id") Long tenantHeader,
                         @RequestParam("tenantId") Long tenantId,
                         @RequestParam("projectId") Long projectId,
                         @RequestParam("period") String period,
                         @RequestHeader(ProjectProfitDelegation.ORDER_HEADER) String delegation);

    /** 项目服务返回的权威归属。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Scope(Long tenantId, Long projectId, String legalEntityCode, String status) {
    }

    /** 仅为该客户端配置内部服务令牌。 */
    class FeignSupport {
        /** 创建内部认证请求拦截器。 */
        @Bean
        public RequestInterceptor projectOrderInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
