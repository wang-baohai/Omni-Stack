package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 原票据版本的不同内容尝试，后续复核保留两份证据。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_tax_receipt_conflict")
public class FinTaxReceiptConflict extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long receiptId;
    private String contentSha256;
    private String contentJson;
}
