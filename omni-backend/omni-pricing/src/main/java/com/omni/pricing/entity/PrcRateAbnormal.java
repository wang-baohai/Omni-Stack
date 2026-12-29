package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 算价异常队列实体（NO_RATE / NO_FX_RATE / NO_EXTRA_RATE，支持手工消除与一键重算）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rate_abnormal")
public class PrcRateAbnormal extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String abnormalNo;
    private String abnormalType;
    private String awbPrefix;
    private String awbNo;
    private String di;
    private String origin;
    private String dest;
    private String agentSixCode;
    private LocalDate flightDate;
    private String requestPayloadJson;
    private String errorMessage;
    private String status;
    private Integer retryCount;
    private String resolvedBy;
    private LocalDateTime resolvedTime;
    private String resolveRemark;

    @TableLogic
    private Integer deleted;
}
