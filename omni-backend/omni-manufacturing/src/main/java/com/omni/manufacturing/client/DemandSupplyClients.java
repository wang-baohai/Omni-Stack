package com.omni.manufacturing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.result.R;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.internal.InternalFeignHeadersFactory;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos.MaterialBatchAllocation;
import feign.RequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 制造 MRP 依赖的跨域只读客户端。
 *
 * @author Omni-Stack Team
 */
public interface DemandSupplyClients {

    /** Sales 未履约需求。 */
    @FeignClient(name = "omni-sales", contextId = "manufacturingSalesDemand",
            configuration = FeignSupport.class)
    interface SalesClient {
        /**
         * 查询未履约需求。
         *
         * @param tenantId 租户
         * @param from 起始日期
         * @param to 截止日期
         * @return 需求
         */
        @GetMapping("/api/internal/sales/demand")
        R<DemandView> demand(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestParam("from") String from,
                @RequestParam("to") String to);
    }

    /** Procurement 未交供给。 */
    @FeignClient(name = "omni-procurement", contextId = "manufacturingProcurementSupply",
            configuration = FeignSupport.class)
    interface ProcurementClient {
        /**
         * 查询未交供给。
         *
         * @param tenantId 租户请求头
         * @param tenantParam 租户参数
         * @param legalEntityCode 计划法人
         * @return 供给
         */
        @GetMapping("/api/internal/procurement/open-supply")
        R<List<SupplyLine>> openSupply(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestParam("legalEntityCode") String legalEntityCode);
    }

    /** Inventory 可用量。 */
    @FeignClient(name = "omni-inventory", contextId = "manufacturingInventory",
            configuration = FeignSupport.class)
    interface InventoryClient {
        /**
         * 查询库存余额。
         *
         * @param tenantId 租户
         * @param warehouseCode 仓库
         * @param skuCode SKU
         * @return 余额
         */
        @GetMapping("/api/internal/inventory/balances")
        R<InventoryBalance> balance(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestParam("warehouseCode") String warehouseCode,
                @RequestParam("skuCode") String skuCode);

        /**
         * 生产领料出库（C-15）。
         *
         * @param tenantId 租户
         * @param tenantParam 租户参数
         * @param body 领料请求
         * @return 出库结果
         */
        @PostMapping("/api/internal/inventory/production-issues")
        R<MovementResult> productionIssue(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestBody ProductionIssueBody body);

        /**
         * 生产退料入库（C-15）。
         *
         * @param tenantId 租户
         * @param tenantParam 租户参数
         * @param body 退料请求
         * @return 退料结果
         */
        @PostMapping("/api/internal/inventory/production-returns")
        R<MovementResult> productionReturn(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestBody ProductionReturnBody body);

        /**
         * 成品入库（C-16）。
         *
         * @param tenantId 租户
         * @param tenantParam 租户参数
         * @param body 成品入库请求
         * @return 入库结果
         */
        @PostMapping("/api/internal/inventory/production-receipts")
        R<MovementResult> productionReceipt(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestBody ProductionReceiptBody body);

        /**
         * 隔离批次入库。
         *
         * @param tenantId 租户
         * @param tenantParam 租户参数
         * @param body 批次请求
         * @return 批次结果
         */
        @PostMapping("/api/internal/inventory/warehouse/batches")
        R<BatchResult> receiveQuarantineBatch(
                @RequestHeader("X-Tenant-Id") Long tenantId,
                @RequestParam("tenantId") Long tenantParam,
                @RequestBody QuarantineBatchBody body);
    }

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
        public RequestInterceptor manufacturingInternalInterceptor(
                ServiceIdentityProperties properties, InternalFeignHeadersFactory factory) {
            return factory.create(properties.getInternalApi().getToken());
        }
    }

    /** 未履约需求。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class DemandView {
        private List<DemandLine> lines;

        public List<DemandLine> getLines() { return lines; }
        public void setLines(List<DemandLine> lines) { this.lines = lines; }
    }

    /** 需求行。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class DemandLine {
        private String legalEntityCode;
        private String orderNo;
        private Long skuId;
        private String skuCode;
        private String skuName;
        private String unit;
        private String remainingQty;
        private String dueDate;

        public String getLegalEntityCode() { return legalEntityCode; }
        public void setLegalEntityCode(String legalEntityCode) { this.legalEntityCode = legalEntityCode; }
        public String getOrderNo() { return orderNo; }
        public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
        public Long getSkuId() { return skuId; }
        public void setSkuId(Long skuId) { this.skuId = skuId; }
        public String getSkuCode() { return skuCode; }
        public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
        public String getSkuName() { return skuName; }
        public void setSkuName(String skuName) { this.skuName = skuName; }
        public String getUnit() { return unit; }
        public void setUnit(String unit) { this.unit = unit; }
        public String getRemainingQty() { return remainingQty; }
        public void setRemainingQty(String remainingQty) { this.remainingQty = remainingQty; }
        public String getDueDate() { return dueDate; }
        public void setDueDate(String dueDate) { this.dueDate = dueDate; }
    }

    /** 未交供给行。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record SupplyLine(String legalEntityCode, String materialId, String materialCode,
                      String unit, String remainingQty) {
    }


    /** 库存余额。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class InventoryBalance {
        private String availableQty;

        public String getAvailableQty() { return availableQty; }
        public void setAvailableQty(String availableQty) { this.availableQty = availableQty; }
    }

    /** 库存移动结果。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class MovementResult {
        private Long movementId;
        private String skuCode;
        private String quantity;
        private String unitCost;
        private String value;
        private String batchNo;
        private List<MaterialBatchAllocation> batchAllocations;

        public Long getMovementId() { return movementId; }
        public void setMovementId(Long movementId) { this.movementId = movementId; }
        public String getSkuCode() { return skuCode; }
        public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
        public String getQuantity() { return quantity; }
        public void setQuantity(String quantity) { this.quantity = quantity; }
        public String getUnitCost() { return unitCost; }
        public void setUnitCost(String unitCost) { this.unitCost = unitCost; }
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
        public String getBatchNo() { return batchNo; }
        public void setBatchNo(String batchNo) { this.batchNo = batchNo; }
        public List<MaterialBatchAllocation> getBatchAllocations() { return batchAllocations; }
        public void setBatchAllocations(List<MaterialBatchAllocation> batchAllocations) {
            this.batchAllocations = batchAllocations;
        }
    }

    /** 批次结果。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class BatchResult {
        private Long id;
        private String batchNo;
        private String qualityStatus;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getBatchNo() { return batchNo; }
        public void setBatchNo(String batchNo) { this.batchNo = batchNo; }
        public String getQualityStatus() { return qualityStatus; }
        public void setQualityStatus(String qualityStatus) { this.qualityStatus = qualityStatus; }
    }

    /** 生产领料请求体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ProductionIssueBody {
        private String warehouseCode;
        private String skuCode;
        private String quantity;
        private String batchNo;
        private String sourceActionId;
        private String sourceDocumentId;
        private String businessDate;

        public String getWarehouseCode() { return warehouseCode; }
        public void setWarehouseCode(String warehouseCode) { this.warehouseCode = warehouseCode; }
        public String getSkuCode() { return skuCode; }
        public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
        public String getQuantity() { return quantity; }
        public void setQuantity(String quantity) { this.quantity = quantity; }
        public String getBatchNo() { return batchNo; }
        public void setBatchNo(String batchNo) { this.batchNo = batchNo; }
        public String getSourceActionId() { return sourceActionId; }
        public void setSourceActionId(String sourceActionId) { this.sourceActionId = sourceActionId; }
        public String getSourceDocumentId() { return sourceDocumentId; }
        public void setSourceDocumentId(String sourceDocumentId) { this.sourceDocumentId = sourceDocumentId; }
        public String getBusinessDate() { return businessDate; }
        public void setBusinessDate(String businessDate) { this.businessDate = businessDate; }
    }

    /** 生产退料请求体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ProductionReturnBody extends ProductionIssueBody {
        private String originalIssueActionId;

        public String getOriginalIssueActionId() { return originalIssueActionId; }
        public void setOriginalIssueActionId(String originalIssueActionId) {
            this.originalIssueActionId = originalIssueActionId;
        }
    }

    /** 成品入库请求体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class ProductionReceiptBody extends ProductionIssueBody {
        private String unitCost;
        private String approvedValue;

        public String getUnitCost() { return unitCost; }
        public void setUnitCost(String unitCost) { this.unitCost = unitCost; }
        public String getApprovedValue() { return approvedValue; }
        public void setApprovedValue(String approvedValue) { this.approvedValue = approvedValue; }
    }

    /** 隔离批次请求体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    class QuarantineBatchBody {
        private String warehouseCode;
        private String skuCode;
        private String batchNo;
        private String quantity;
        private String unitCost;
        private String qualityStatus;
        private String sourceActionId;
        private String sourceDocumentId;
        private String businessDate;

        public String getWarehouseCode() { return warehouseCode; }
        public void setWarehouseCode(String warehouseCode) { this.warehouseCode = warehouseCode; }
        public String getSkuCode() { return skuCode; }
        public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
        public String getBatchNo() { return batchNo; }
        public void setBatchNo(String batchNo) { this.batchNo = batchNo; }
        public String getQuantity() { return quantity; }
        public void setQuantity(String quantity) { this.quantity = quantity; }
        public String getUnitCost() { return unitCost; }
        public void setUnitCost(String unitCost) { this.unitCost = unitCost; }
        public String getQualityStatus() { return qualityStatus; }
        public void setQualityStatus(String qualityStatus) { this.qualityStatus = qualityStatus; }
        public String getSourceActionId() { return sourceActionId; }
        public void setSourceActionId(String sourceActionId) { this.sourceActionId = sourceActionId; }
        public String getSourceDocumentId() { return sourceDocumentId; }
        public void setSourceDocumentId(String sourceDocumentId) { this.sourceDocumentId = sourceDocumentId; }
        public String getBusinessDate() { return businessDate; }
        public void setBusinessDate(String businessDate) { this.businessDate = businessDate; }
    }
}
