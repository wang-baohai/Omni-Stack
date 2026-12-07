package com.omni.sales.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;

/**
 * Inventory 内部履约客户端（C-07/C-08/C-09）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-inventory", contextId = "salesInventoryClient",
        configuration = InventoryInternalClient.FeignConfig.class)
public interface InventoryInternalClient {

    /** 预留。 */
    @PostMapping("/api/internal/inventory/reservations")
    R<ReservationResult> reserve(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                                 @RequestParam("tenantId") Long tenantId,
                                 @RequestBody ReserveCommand command);

    /** 释放预留。 */
    @PostMapping("/api/internal/inventory/reservations/{id}/release")
    R<ReservationResult> release(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                                 @RequestParam("tenantId") Long tenantId,
                                 @PathVariable("id") Long id);

    /** 出库。 */
    @PostMapping("/api/internal/inventory/issues")
    R<IssueResult> issue(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                         @RequestParam("tenantId") Long tenantId,
                         @RequestBody IssueCommand command);

    /** 客户销退。 */
    @PostMapping("/api/internal/inventory/customer-returns")
    R<ReturnResult> customerReturn(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                                   @RequestParam("tenantId") Long tenantId,
                                   @RequestBody ReturnCommand command);

    /** 余额。 */
    @GetMapping("/api/internal/inventory/balances")
    R<BalanceResult> balance(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                             @RequestParam("tenantId") Long tenantId,
                             @RequestParam("warehouseCode") String warehouseCode,
                             @RequestParam("skuCode") String skuCode);

    /** 预留命令。 */
    @Data
    class ReserveCommand implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private String skuCode;
        private String quantity;
        private String sourceActionId;
        private String businessDate;
    }

    /** 出库命令。 */
    @Data
    class IssueCommand implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private String skuCode;
        private String quantity;
        private String sourceActionId;
        private String sourceDocumentId;
        private Long reservationId;
        private String businessDate;
    }

    /** 销退命令。 */
    @Data
    class ReturnCommand implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String warehouseCode;
        private String skuCode;
        private String quantity;
        private String sourceActionId;
        private String originalIssueActionId;
        private String sourceDocumentId;
        private String businessDate;
    }

    /** 预留结果。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ReservationResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String quantity;
        private String status;
        private String sourceActionId;
    }

    /** 出库结果。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class IssueResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long movementId;
        private String quantity;
        private String unitCost;
        private String value;
    }

    /** 销退结果。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ReturnResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long movementId;
        private String quantity;
        private String unitCost;
        private String value;
    }

    /** 余额结果。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class BalanceResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String availableQty;
        private String pendingQty;
        private String rejectedQty;
        private String reservedQty;
        private String avgCost;
        private String value;
    }

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignConfig {
        /**
         * 注入内部令牌。
         *
         * @param properties 服务身份配置
         * @param factory 请求头工厂
         * @return 拦截器
         */
        @Bean
        public RequestInterceptor salesInventoryTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
