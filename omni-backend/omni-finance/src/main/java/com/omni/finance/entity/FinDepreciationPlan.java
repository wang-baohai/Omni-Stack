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
 * 折旧计划。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_depreciation_plan")
public class FinDepreciationPlan extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long ledgerId;
    private Long fixedAssetId;
    private String periodCode;
    private BigDecimal amount;
    private String status;
    private Long voucherId;
    private String actionKey;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
