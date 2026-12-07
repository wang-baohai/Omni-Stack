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
 * 物料计划建议。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_plan_line")
public class ManufacturingPlanLine extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long planRunId;
    private Integer lineNo;
    private String suggestionType;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private BigDecimal demandQty;
    private BigDecimal availableQty;
    private BigDecimal inTransitQty;
    private BigDecimal shortageQty;
    private BigDecimal suggestedQty;
    private LocalDate dueDate;
    private String status;
    private String confirmedActionId;
    private Long bomVersionId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
