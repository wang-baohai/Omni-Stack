package com.omni.finance.client;

import com.omni.common.core.finance.StockClosingContracts;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import com.omni.finance.dto.ProcurementMatchDtos;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Procurement 内部匹配上下文客户端（C-10）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-procurement", contextId = "financeProcurementClient",
        configuration = ProcurementInternalClient.FeignConfig.class)
public interface ProcurementInternalClient {

    /**
     * 查询采购订单按行匹配数量与价格。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param poId 采购订单 ID
     * @return 匹配上下文
     */
    @GetMapping("/api/internal/procurement/purchase-orders/{poId}/match-context")
    R<ProcurementMatchDtos.MatchContext> matchContext(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("poId") Long poId);

    /** 查询 C-14 原退货动作及同一采购快照的匹配范围。 */
    @GetMapping("/api/internal/procurement/purchase-orders/return-match-context")
    R<ProcurementMatchDtos.ReturnMatchContext> returnMatchContext(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("requestId") String requestId);

    /** 查询试点切换日的采购批次及控制额。 */
    @GetMapping("/api/internal/procurement/purchase-orders/opening-receipts")
    R<List<OrderOpeningDtos.CutoverReceipt>> openingReceipts(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam("openingDate") String openingDate);

    /** 读取关账截止范围内的采购源单回执。 */
    @GetMapping("/api/internal/procurement/purchase-orders/closing-stock-actions")
    R<StockClosingContracts.Summary> closingStockActions(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("legalEntityCode") String legalEntityCode,
            @RequestParam(value = "fromDate", required = false) String fromDate,
            @RequestParam("asOfDate") String asOfDate);

    /** Feign 内部认证配置。 */
    @Configuration
    class FeignConfig {
        /**
         * 注入服务间共享令牌。
         *
         * @param properties 服务身份配置
         * @param factory 内部请求头工厂
         * @return 请求拦截器
         */
        @Bean
        public RequestInterceptor financeInternalTokenInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }
}
