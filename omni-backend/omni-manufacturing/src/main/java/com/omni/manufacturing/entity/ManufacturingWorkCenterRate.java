package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 工作中心批准费率。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_work_center_rate")
public class ManufacturingWorkCenterRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workCenterId;
    private BigDecimal ratePerHour;
    private LocalDate effectiveFrom;
    private String approvedBy;
    private String approvalRef;
    private Long registeredByUserId;
    private String status;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
