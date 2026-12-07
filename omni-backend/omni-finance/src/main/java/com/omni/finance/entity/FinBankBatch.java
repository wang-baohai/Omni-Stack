package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 银行回单批次。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_bank_batch")
public class FinBankBatch extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String legalEntityCode;
    private String batchKey;
    private String accountCode;
    private String fileName;
    private String status;
    private Integer rowCount;
    private Long statementAccountId;
    private String payloadSha256;
    private String fileSha256;
    private BigDecimal openingBalance;
    private BigDecimal closingBalance;
    private LocalDate fromDate;
    private LocalDate throughDate;
    private Integer duplicateCount;
    private String differenceReason;
    private String resolutionReference;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
