package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 算价引擎 v2 结构化追踪日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_freight_calc_log")
public class PrcFreightCalcLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String traceId;
    private String awbPrefix;
    private String awbNo;
    private String di;
    private String origin;
    private String dest;
    private String agentSixCode;
    private String salesPolicyCode;
    private String matchedRateType;
    private Long matchedAgreementId;
    private String matchedAgreementNo;
    private String pricingMeth;
    private String actualRateClass;
    private BigDecimal billableWeight;
    private BigDecimal unitPrice;
    private BigDecimal freightCharge;
    private BigDecimal extraTotal;
    private BigDecimal commissionAmount;
    private BigDecimal totalCharge;
    private String currencyCode;
    private BigDecimal exchangeRate;
    private Integer faceChargeAdjusted;
    private String extraDetailsJson;
    private String segmentAllocJson;
    private String filterTraceJson;
    private String calcStatus;
    private Long elapsedMs;
    private String remark;

    @TableLogic
    private Integer deleted;
}
