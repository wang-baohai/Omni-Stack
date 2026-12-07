package com.omni.hr.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** HR 审阅并冻结的工资输入批次。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("hr_payroll_input_batch")
public class HrPayrollInputBatch extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String legalEntityCode;
    private String periodCode;
    private String batchKey;
    private String sourceSha256;
    private String approvalRef;
    private Long reviewedBy;
    private String summaryJson;
}
