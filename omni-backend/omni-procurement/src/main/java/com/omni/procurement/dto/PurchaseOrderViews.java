package com.omni.procurement.dto;

import com.omni.common.core.finance.TaxConfigurationContracts;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购订单响应 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PurchaseOrderViews {

    private PurchaseOrderViews() {
    }

    /** 采购订单列表摘要。 */
    @Data
    public static class Summary implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 主键。 */ private Long id;
        /** 采购订单号。 */ private String poNo;
        /** 来源类型 RFQ、DIRECT、REPLACEMENT 或 OPENING。 */ private String sourceType;
        /** 旧账来源键。 */ private String openingSourceKey;
        /** 运营切换日。 */ private LocalDate openingDate;
        /** 法人编码快照。 */ private String legalEntityCode;
        /** 来源 RFQ ID。 */ private Long rfqId;
        /** 供应商 ID。 */ private Long supplierId;
        /** 供应商名称快照。 */ private String supplierNameSnapshot;
        /** 订单标题。 */ private String title;
        /** 订单总金额。 */
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(
                using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class)
        @tools.jackson.databind.annotation.JsonSerialize(
                using = tools.jackson.databind.ser.std.ToStringSerializer.class)
        private BigDecimal totalAmount;
        /** 币种。 */ private String currencyCode;
        /** 订单状态。 */ private String status;
        /** 订单发送时间。 */ private LocalDateTime orderTime;
        /** 预计交付日期。 */ private LocalDate expectedDeliveryDate;
        /** 实际全部收货日期。 */ private LocalDate actualDeliveryDate;
        /** 掩码收货地址。 */ private String deliveryAddressMasked;
        /** 掩码联系人。 */ private String contactNameMasked;
        /** 掩码联系电话。 */ private String contactPhoneMasked;
        /** 负责人用户 ID。 */ private Long ownerUserId;
        /** 负责人组织 ID。 */ private Long ownerUnitId;
        /** 乐观锁版本。 */ private Integer version;
        /** 创建时间。 */ private LocalDateTime createTime;
        /** 更新时间。 */ private LocalDateTime updateTime;
    }

    /** 采购订单详情。 */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Detail extends Summary {
        @Serial private static final long serialVersionUID = 1L;
        /** 报价 ID。 */ private Long quotationId;
        /** 报价版本。 */ private Integer quotationVersion;
        /** 完整收货地址。 */ private String deliveryAddress;
        /** 完整联系人。 */ private String contactName;
        /** 完整联系电话。 */ private String contactPhone;
        /** 订单行。 */ private List<Line> lines;
        /** 关单时的不可变核销快照。 */ private CloseSnapshot close;
        /** 补货单的原采购及已确认退货。 */ private ReplacementSource replacementSource;
    }

    /** 补货单的原单据引用。 */
    public record ReplacementSource(Long poId, Long poLineId, Long returnId, String returnNo,
                                    String quantity) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 采购订单关单时按行保存的核销依据。 */
    public record CloseSnapshot(String closeNo, String reason, boolean waivedRemaining,
                               LocalDateTime closedTime, Long closedByUserId, String closedBy,
                               List<CloseLine> lines) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 关单前的数量快照及待交核销量。 */
    public record CloseLine(Long poLineId, String orderedQty, String receivedQty, String returnedQty,
                            String waivedQty, String invoiceEligibleQty) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 采购订单行及累计收货进度。 */
    @Data
    public static class Line implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 主键。 */ private Long id;
        /** 行号。 */ private Integer lineNo;
        /** 来源 RFQ 行 ID。 */ private Long rfqLineId;
        /** 物料 ID。 */ private Long materialId;
        /** 行级项目 ID。 */ private Long projectId;
        /** 物料编码快照。 */ private String materialCode;
        /** 物料名称快照。 */ private String materialName;
        /** 品类编码快照。 */ private String categoryCode;
        /** 计量单位快照。 */ private String unit;
        /** 订单数量。 */
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(
                using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class)
        @tools.jackson.databind.annotation.JsonSerialize(
                using = tools.jackson.databind.ser.std.ToStringSerializer.class)
        private BigDecimal quantity;
        /** 中标单价。 */
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(
                using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class)
        @tools.jackson.databind.annotation.JsonSerialize(
                using = tools.jackson.databind.ser.std.ToStringSerializer.class)
        private BigDecimal unitPrice;
        /** 行金额。 */
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(
                using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class)
        @tools.jackson.databind.annotation.JsonSerialize(
                using = tools.jackson.databind.ser.std.ToStringSerializer.class)
        private BigDecimal totalPrice;
        /** 下单时的未税金额及税额估算。 */ private TaxConfigurationContracts.Snapshot taxSnapshot;
        /** 报价交付天数。 */ private Integer deliveryDays;
        /** 行预计交付日期。 */ private LocalDate expectedDeliveryDate;
        /** 已确认累计收货数量。 */
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(
                using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class)
        @tools.jackson.databind.annotation.JsonSerialize(
                using = tools.jackson.databind.ser.std.ToStringSerializer.class)
        private BigDecimal receivedQuantity;
        /** 剩余可收数量。 */
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(
                using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class)
        @tools.jackson.databind.annotation.JsonSerialize(
                using = tools.jackson.databind.ser.std.ToStringSerializer.class)
        private BigDecimal remainingQuantity;
        /** 行备注快照。 */ private String remark;
        /** 乐观锁版本。 */ private Integer version;
    }

    /** 内部计划使用的采购待交摘要。 */
    @Data
    public static class OpenSupplyLine implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String legalEntityCode;
        private String materialId;
        private String materialCode;
        /** 兼容按相同采购物料编码匹配的旧客户端。 */
        private String skuCode;
        private String unit;
        private String remainingQty;
        private String expectedDate;
    }

}
