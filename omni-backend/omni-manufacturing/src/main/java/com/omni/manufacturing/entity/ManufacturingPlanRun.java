package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 物料计划运行。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_plan_run")
public class ManufacturingPlanRun extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private String runNo;
    private String requestId;
    private LocalDate demandFrom;
    private LocalDate demandTo;
    private String status;
    private String inputWatermark;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
