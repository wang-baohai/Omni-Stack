package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 在制成本归集。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_cost_collection")
public class ManufacturingCostCollection extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private String sourceType;
    private String sourceActionId;
    private BigDecimal amount;
    private String period;
    private String status;
    private String memo;
    private LocalDate businessDate;
    private Long operationId;
    private BigDecimal operationMinutes;
    private Long rateId;
    private BigDecimal ratePerHour;
    private String rateApprovalRef;
    private Long voucherId;
    private String postingRuleVersion;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String postingFailure;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
