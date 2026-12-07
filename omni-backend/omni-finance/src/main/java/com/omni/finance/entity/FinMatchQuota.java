package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 采购行匹配额度。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_match_quota")
public class FinMatchQuota extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private Long poLineId;
    private BigDecimal matchedQty;
    private BigDecimal matchedAmount;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
