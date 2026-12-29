package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 运力编排机队主表实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_capacity_aircraft")
public class FltCapacityAircraft extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String acNo;
    private String acType;
    private Integer planPriority;
    private Integer isValid;
    private Integer maxDayHours;
    private String defaultAirport;
    private String remarks;
    @TableLogic private Integer deleted;
}
