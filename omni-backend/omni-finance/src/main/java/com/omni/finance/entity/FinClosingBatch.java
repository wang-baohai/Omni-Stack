package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/** 关账批次。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_closing_batch")
public class FinClosingBatch extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long periodId;
    private String periodCode;
    private String batchKey;
    private String requestSha256;
    private String status;
    private String checkResult;
    private String watermark;
    private String wipSnapshot;
    private String reconciliationSnapshot;
    private LocalDateTime closedTime;
    private Long closingVoucherId;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
