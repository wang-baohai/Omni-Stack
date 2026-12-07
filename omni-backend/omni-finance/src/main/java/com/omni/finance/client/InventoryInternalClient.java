package com.omni.finance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Inventory 库存估值内部客户端（C-11）。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-inventory", contextId = "financeInventoryValuation",
        configuration = InventoryInternalClient.FeignSupport.class)
public interface InventoryInternalClient {

    /**
     * 查询仓库估值。
     *
     * @param headerTenantId 租户请求头
     * @param tenantId 租户参数
     * @param warehouseCode 仓库编码
     * @param asOfDate 截止日期
     * @return 估值
     */
    @GetMapping("/api/internal/inventory/valuation")
    R<ValuationView> valuation(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("warehouseCode") String warehouseCode,
            @RequestParam("asOfDate") String asOfDate);

    /** 提交已核对的库存期初，或回放同一已提交批次。 */
    @PostMapping("/api/internal/inventory/openings")
    R<InventoryOpeningContracts.Receipt> importOpening(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestBody InventoryOpeningContracts.Command command);

    /** 读取同批已提交的库存期初回执。 */
    @GetMapping("/api/internal/inventory/openings")
    R<InventoryOpeningContracts.Receipt> openingReceipt(@RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId, @RequestParam("batchKey") String batchKey);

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
        public RequestInterceptor financeInventoryInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 估值视图。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ValuationView {
        private String warehouseCode;
        private String legalEntityCode;
        private String asOfDate;
        private String totalQty;
        private String pendingQty;
        private String totalValue;
        private String basis;
        private String effectiveAsOfDate;
        private Boolean valuationComplete;

        public String getWarehouseCode() { return warehouseCode; }
        public void setWarehouseCode(String warehouseCode) { this.warehouseCode = warehouseCode; }
        /** @return 仓库所属法人编码。 */
        public String getLegalEntityCode() { return legalEntityCode; }
        /** @param legalEntityCode 仓库所属法人编码。 */
        public void setLegalEntityCode(String legalEntityCode) { this.legalEntityCode = legalEntityCode; }
        public String getAsOfDate() { return asOfDate; }
        public void setAsOfDate(String asOfDate) { this.asOfDate = asOfDate; }
        public String getTotalQty() { return totalQty; }
        public void setTotalQty(String totalQty) { this.totalQty = totalQty; }
        public String getPendingQty() { return pendingQty; }
        public void setPendingQty(String pendingQty) { this.pendingQty = pendingQty; }
        public String getTotalValue() { return totalValue; }
        public void setTotalValue(String totalValue) { this.totalValue = totalValue; }
        public String getBasis() { return basis; }
        public void setBasis(String basis) { this.basis = basis; }
        /** @return Inventory 实际采用的估值日期。 */
        public String getEffectiveAsOfDate() { return effectiveAsOfDate; }
        /** @param effectiveAsOfDate Inventory 实际采用的估值日期。 */
        public void setEffectiveAsOfDate(String effectiveAsOfDate) { this.effectiveAsOfDate = effectiveAsOfDate; }
        /** @return 数量和价值是否有完整的估值依据。 */
        public Boolean getValuationComplete() { return valuationComplete; }
        /** @param valuationComplete 数量和价值是否有完整的估值依据。 */
        public void setValuationComplete(Boolean valuationComplete) { this.valuationComplete = valuationComplete; }

        /**
         * 校验业务期末对账使用的估值范围和日期。
         *
         * @param warehouse 关账纳入的仓库
         * @param legalEntity 关账账簿所属法人
         * @param cutoff 期末截止日
         * @return 估值是否足以用于对账
         */
        public boolean matches(String warehouse, String legalEntity, String cutoff) {
            return warehouse.equals(warehouseCode)
                    && legalEntity != null && !legalEntity.isBlank() && legalEntity.equals(legalEntityCode)
                    && cutoff.equals(asOfDate)
                    && cutoff.equals(effectiveAsOfDate)
                    && Boolean.TRUE.equals(valuationComplete)
                    && totalValue != null;
        }
    }
}
