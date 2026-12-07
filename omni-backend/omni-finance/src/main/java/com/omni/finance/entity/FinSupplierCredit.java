package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 已入账的采购红字子账，沿票据和库存退货追溯。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_supplier_credit")
public class FinSupplierCredit extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long originalReceiptId;
    private Long invoiceId;
    private Long apBalanceId;
    private Long poLineId;
    private Long projectId;
    private String returnActionId;
    private Long inventoryMovementId;
    private Long voucherId;
    private String providerCode;
    private String externalReceiptNo;
    private String taxTreatment;
    private BigDecimal quantity;
    private BigDecimal netAmount;
    private BigDecimal taxAmount;
    private BigDecimal grossAmount;
    private BigDecimal apAppliedAmount;
    private String recoveryAccountCode;
    private String recoveryMethod;
    private String recoveryApprovalRef;
    private String recoveryPaymentRefs;
}
