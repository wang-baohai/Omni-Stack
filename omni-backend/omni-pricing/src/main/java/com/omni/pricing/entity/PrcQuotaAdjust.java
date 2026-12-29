package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 考核量总量与航班动态调整实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_quota_adjust")
public class PrcQuotaAdjust extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String adjustNo;
    private Long quotaId;
    private String adjustScope;
    private String fltId;
    private LocalDate flightDate;
    private BigDecimal deltaWeight;
    private Integer deltaUldCount;
    private String reason;
    private String status;
    @TableLogic private Integer deleted;
}
