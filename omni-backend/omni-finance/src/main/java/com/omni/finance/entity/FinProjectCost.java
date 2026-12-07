package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 项目成本与收入归集。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_project_cost")
public class FinProjectCost extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long projectId;
    private String sourceType;
    private String sourceActionId;
    private BigDecimal amount;
    private String period;
    private String status;
    private String memo;
    private Long voucherId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
