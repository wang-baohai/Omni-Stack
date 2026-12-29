package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 周/月运力编排计划主表实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_capacity_plan")
public class FltCapacityPlan extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String planNo;
    private String planName;
    private String planType;
    private String planSeason;
    private Integer planVersion;
    private LocalDate planStartDate;
    private LocalDate planEndDate;
    private String scheduleMode;
    private Integer totalFlight;
    private Integer planFlight;
    private String isPublish;
    private LocalDateTime publishTime;
    @TableLogic private Integer deleted;
}
