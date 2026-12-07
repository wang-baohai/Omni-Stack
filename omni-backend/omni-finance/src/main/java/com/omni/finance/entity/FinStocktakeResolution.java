package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 盘点处置申请、可信审批与过账结果。 */
@Data
@TableName("fin_stocktake_resolution")
public class FinStocktakeResolution {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long ledgerId;
    private Long pendingId;
    private String actionId;
    private String requestId;
    private String businessKey;
    private Long modelVersionId;
    private String processInstanceId;
    private Long applicantUserId;
    private String applicantName;
    private String intentJson;
    private String intentHash;
    private String status;
    private String decisionResult;
    private Long decisionUserId;
    private LocalDateTime decisionTime;
    private String eventId;
    private Long voucherId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String failureMessage;
}
