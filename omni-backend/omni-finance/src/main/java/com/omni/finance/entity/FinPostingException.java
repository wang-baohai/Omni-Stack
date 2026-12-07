package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 财务过账异常。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_posting_exception")
public class FinPostingException extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long inboxEventId;
    private String sourceDomain;
    private String sourceActionId;
    private String postingType;
    private String status;
    private String failureCode;
    private String failureMessage;
    private String payloadSha256;
    private Integer retryCount;
    private Long resolvedVoucherId;
    private String payloadJson;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
