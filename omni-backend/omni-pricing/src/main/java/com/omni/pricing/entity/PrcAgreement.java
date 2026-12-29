package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 运价协议主表实体（草稿、审批中与已发布态）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_agreement")
public class PrcAgreement extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String agreementNo;
    private String agreementName;
    private Long templateL2Id;
    private String pricingMeth;
    private String salesPolicyCode;
    private String di;
    private String agentSixCode;
    private Long agentGroupId;
    private String vipCode;
    private String productCode;
    private String currencyCode;
    private String areaCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    /** DRAFT / APPROVING / PUBLISHED / REJECTED / EXPIRED / DELETED */
    private String status;
    private Integer versionNo;
    private Long parentAgreementId;
    /** 正式发布时间（审批回调幂等锚点） */
    private LocalDateTime publishTime;
    private String workflowRequestId;
    private String workflowBusinessKey;
    private String processInstanceId;
    private Integer approvalAttempt;
    private String remark;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
