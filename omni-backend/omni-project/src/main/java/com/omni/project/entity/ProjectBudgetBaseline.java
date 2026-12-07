package com.omni.project.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 预算基线。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prj_budget_baseline")
public class ProjectBudgetBaseline extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long projectId;
    private Integer versionNo;
    private BigDecimal budgetAmount;
    private String currencyCode;
    private String approvedBy;
    private LocalDateTime approvedAt;
    private String status;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
