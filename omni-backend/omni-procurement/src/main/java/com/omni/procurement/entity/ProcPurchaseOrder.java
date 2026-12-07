package com.omni.procurement.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 采购订单聚合根。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("proc_purchase_order")
public class ProcPurchaseOrder extends ProcOwnedEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户内采购订单编号。 */
    private String poNo;

    /** 来源类型 RFQ、DIRECT、REPLACEMENT 或 OPENING。 */
    private String sourceType;

    /** 旧账来源键和业务切换日，供已导入订单追溯。 */
    private String openingSourceKey;
    private LocalDate openingDate;

    /** 关闭原订单后生成补货草稿时唯一关联的退货单。 */
    private Long replacementReturnId;

    /** 法人编码快照。 */
    private String legalEntityCode;

    /** 直采请求幂等键。 */
    private String requestId;

    /** 直采请求内容摘要。 */
    private String requestFingerprint;

    /** 来源询价单 ID。 */
    private Long rfqId;

    /** 中标供应商 ID。 */
    private Long supplierId;

    /** 定点时供应商名称快照。 */
    private String supplierNameSnapshot;

    /** 采购合同 ID。 */
    private Long contractId;

    /** 合同编号快照。 */
    private String contractNoSnapshot;

    /** 合同条款快照。 */
    private String contractTermsSnapshot;

    /** SRM 中标报价 ID。 */
    private Long quotationId;

    /** SRM 中标报价版本。 */
    private Integer quotationVersion;

    /** 订单标题。 */
    private String title;

    /** 服务端核算的订单总金额。 */
    private BigDecimal totalAmount;

    /** ISO 4217 币种编码。 */
    private String currencyCode;

    /** DRAFT/SENT/CONFIRMED/PARTIAL_RECEIVED/RECEIVED/CLOSED/CANCELLED。 */
    private String status;

    /** 订单发送时间。 */
    private LocalDateTime orderTime;

    /** 预计交付日期。 */
    private LocalDate expectedDeliveryDate;

    /** 实际全部收货日期。 */
    private LocalDate actualDeliveryDate;

    /** 收货地址。 */
    private String deliveryAddress;

    /** 收货联系人。 */
    private String contactName;

    /** 收货联系电话。 */
    private String contactPhone;

    /** 关单记录 ID。 */
    private Long closeId;

    /** 关单时间。 */
    private LocalDateTime closedTime;
}
