package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import lombok.Data;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * Sales 内部订单/履约客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-sales", contextId = "financeSalesClient",
        configuration = SalesInternalClient.FeignConfig.class)
public interface SalesInternalClient {

    /** 读取订单与履约。 */
    @GetMapping("/api/internal/sales/orders/{id}")
    R<OrderWithFulfillment> order(@RequestHeader("X-Tenant-Id") Long headerTenantId,
                                  @RequestParam("tenantId") Long tenantId,
                                  @PathVariable("id") Long id);

    /**
     * 汇总已确认订单扣除销退后的未开票净额。
     *
     * @param headerTenantId  租户请求头
     * @param tenantId        租户参数
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @param currencyCode    币种
     * @return 未开票净额汇总
     */
    @GetMapping("/api/internal/sales/orders/open-unbilled-summary")
    R<OpenUnbilledSummary> openUnbilledSummary(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("partnerId") Long partnerId,
            @RequestParam("currencyCode") String currencyCode);

    /** 读取已授权项目的履约凭证来源，每页最多一百条。 */
    @GetMapping("/api/internal/sales/orders/project-movements")
    R<List<FulfillmentView>> projectMovements(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("projectId") Long projectId,
            @RequestParam(value = "afterId", required = false) Long afterId);

    /** 查询试点切换日的销售批次及控制额。 */
    @GetMapping("/api/internal/sales/orders/opening-receipts")
    R<List<OrderOpeningDtos.CutoverReceipt>> openingReceipts(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("openingDate") String openingDate);

    /** 读取关账截止范围内的销售源单回执。 */
    @GetMapping("/api/internal/sales/orders/closing-stock-actions")
    R<StockClosingContracts.Summary> closingStockActions(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam(value = "fromDate", required = false) String fromDate,
            @RequestParam("asOfDate") String asOfDate);

    /** 订单与履约。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class OrderWithFulfillment implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private OrderView order;
        private List<FulfillmentView> fulfillments;
    }

    /** 未开票净额汇总。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class OpenUnbilledSummary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 未开票净额（十进制字符串）。 */
        private String totalAmount;
        /** 订单数量。 */
        private int orderCount;
    }

    /** 订单。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class OrderView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String orderNo;
        private Long partnerId;
        private String status;
        private String currencyCode;
        private String legalEntityCode;
        private LocalDate openingDate;
        private String totalAmount;
        private List<OrderLineView> lines;
    }

    /** 订单行。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class OrderLineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Integer lineNo;
        private Long projectId;
        private Long quoteLineId;
        private Integer quoteVersion;
        private String skuCode;
        private String quantity;
        private String unitPrice;
        private String discountRate;
        private String fulfilledQty;
        private String returnedQty;
        private TaxConfigurationContracts.Snapshot taxSnapshot;
    }

    /** 履约动作。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    class FulfillmentView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long orderId;
        private Long orderLineId;
        private Long projectId;
        private String actionType;
        private String actionId;
        private String quantity;
        private String status;
        private Long inventoryRefId;
        private String originalActionId;
    }

    /** Feign 内部认证配置（非全局 @Configuration，仅作用于本客户端子上下文）。 */
    class FeignConfig {
        /** 注入内部令牌。 */
        @Bean
        public RequestInterceptor financeSalesTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
