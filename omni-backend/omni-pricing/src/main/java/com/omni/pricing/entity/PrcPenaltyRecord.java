package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 空舱违约金账单实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_penalty_record")
public class PrcPenaltyRecord extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String billNo;
    private String batchNo;
    private Long quotaId;
    private String agreementNo;
    private String agentSixCode;
    private Long ruleId;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private BigDecimal shortfallWeight;
    private BigDecimal unitPenalty;
    private BigDecimal penaltyAmount;
    private String currencyCode;
    private String status;
    private String remark;
    @TableLogic private Integer deleted;
}
