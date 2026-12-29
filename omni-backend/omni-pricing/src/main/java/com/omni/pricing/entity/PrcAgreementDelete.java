package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 已发布运价协议审批删除申请实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_agreement_delete")
public class PrcAgreementDelete extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String deleteNo;
    private Long agreementId;
    private String agreementNo;
    private String reason;
    private String status;
    private String workflowRequestId;
    private String workflowBusinessKey;
    private String processInstanceId;
    private Integer approvalAttempt;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
