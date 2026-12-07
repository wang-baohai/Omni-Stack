package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 期初导入批次。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_opening_batch")
public class FinOpeningBatch extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String batchKey;
    private String payloadSha256;
    private String status;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private Long voucherId;
    private String memo;
    private String subledgerSourceSystem;
    private String subledgerSha256;
    private String fixedAssetSha256;
    private String fixedAssetReceipt;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
