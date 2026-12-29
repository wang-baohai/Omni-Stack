package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 考核量多周期三口径完成追踪实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_quota_period_item")
public class PrcQuotaPeriodItem extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long quotaId;
    private String periodCode;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private BigDecimal plannedWeight;
    private Integer plannedUldCount;
    private BigDecimal marketCompletedWeight;
    private BigDecimal financeCompletedWeight;
    private BigDecimal bookingCompletedWeight;
    private Integer completedUldCount;
    private BigDecimal achievementRate;
    private String status;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
