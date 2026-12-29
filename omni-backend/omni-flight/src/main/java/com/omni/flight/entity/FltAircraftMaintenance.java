package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/** 飞机 A/C 检定检维修计划实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_aircraft_maintenance")
public class FltAircraftMaintenance extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String acNo;
    private String maintenanceType;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String dataSource;
    private String dNo;
    private LocalDateTime opeTime;
    private String remarks;
    @TableLogic private Integer deleted;
}
