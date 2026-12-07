package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import com.omni.common.service.internal.ProjectProfitDelegation;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * Project 内部确认工时客户端（C-17）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-project", contextId = "financeProjectTimesheet",
        configuration = ProjectInternalClient.FeignSupport.class)
public interface ProjectInternalClient {

    /**
     * 以本次用户委托确认项目可见性。
     *
     * @param tenantId 租户头
     * @param tenantParam 租户参数
     * @param projectId 项目 ID
     * @param period 盈利查询期间
     * @param delegation 绑定本次查询的用户委托
     * @return Project 授权决定
     */
    @GetMapping("/api/internal/project/profit-access")
    R<PaymentScope> profitAccess(@RequestHeader("X-Tenant-Id") Long tenantId,
                         @RequestParam("tenantId") Long tenantParam,
                         @RequestParam("projectId") Long projectId,
                         @RequestParam("period") String period,
                         @RequestHeader(ProjectProfitDelegation.HEADER) String delegation);

    /** 核对付款用户的项目范围及权威法人归属。 */
    @GetMapping("/api/internal/project/payment-access")
    R<PaymentScope> paymentAccess(@RequestHeader("X-Tenant-Id") Long tenantId,
                                 @RequestParam("tenantId") Long tenantParam,
                                 @RequestParam("projectId") Long projectId,
                                 @RequestParam("period") String period,
                                 @RequestHeader(ProjectProfitDelegation.PAYMENT_HEADER) String delegation);

    /** 项目服务返回的付款范围。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PaymentScope(Long tenantId, Long projectId, String legalEntityCode, String currencyCode, String status) {
    }

    /**
     * 查询已确认工时费用。
     *
     * @param tenantId 租户
     * @param period 期间
     * @param afterId 游标
     * @return 确认工时费用
     */
    @GetMapping("/api/internal/project/confirmed-timesheets")
    R<ConfirmedTimesheets> confirmedTimesheets(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestParam("tenantId") Long tenantParam,
            @RequestParam("period") String period,
            @RequestParam(value = "afterId", required = false) Long afterId);

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignSupport {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor financeProjectInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 确认工时列表。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ConfirmedTimesheets implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String period;
        private List<ConfirmedLine> items;
    }

    /** 确认工时行。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ConfirmedLine implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long projectId;
        private Long taskId;
        private Long userId;
        private String workDate;
        private String hours;
        private String ratePerHour;
        private String amount;
        private String confirmActionId;
    }
}
