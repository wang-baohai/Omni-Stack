package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/** 编排计划保存时的维修快照实体。 */
@Data
@TableName("flt_capacity_plan_maintenance")
public class FltCapacityPlanMaintenance implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    private Long tenantId;
    private Long planId;
    private String acNo;
    private String maintenanceType;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String dNo;
    private String remarks;
    private LocalDateTime createTime;
}
