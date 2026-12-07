package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 生产移动的分摊明细。批次为空表示已明确记录的非批次领退料。 */
@Data
@TableName("inv_production_allocation")
public class InvProductionAllocation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long movementId;
    private Integer lineNo;
    private Long batchId;
    private String batchNo;
    private String batchSourceActionId;
    private BigDecimal quantity;
    private BigDecimal value;
    private BigDecimal batchValue;
    private Long originalIssueAllocationId;
}
