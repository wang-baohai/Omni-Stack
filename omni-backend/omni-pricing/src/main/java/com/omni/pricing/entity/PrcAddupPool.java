package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 多票/整板/包舱累计池实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_addup_pool")
public class PrcAddupPool extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String addupKey;
    private String addupType;
    private String fltId;
    private String policyType;
    private String agentSixCode;
    private BigDecimal totalWeight;
    private Integer totalUldCount;
    private BigDecimal maxSharedUldWeight;
    private LocalDate calcDate;
    private String status;

    @TableLogic
    private Integer deleted;
}
