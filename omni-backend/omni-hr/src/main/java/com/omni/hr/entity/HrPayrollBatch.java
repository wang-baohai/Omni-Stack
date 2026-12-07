package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 工资汇总批次。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_payroll_batch")
public class HrPayrollBatch extends BaseEntity {
    @Serial
    private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String legalEntityCode;
    private String batchKey;
    private String period;
    private String currencyCode;
    private BigDecimal totalAmount;
    private BigDecimal approvedNetAmount;
    private Integer lineCount;
    private String contentSha256;
    private String linesJson;
    private String status;
    private String approvalRef;
    private String inputBatchKey;
    private String inputSourceSha256;
    private String handoffActionId;
    private Long voucherId;
    private String failureMessage;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
