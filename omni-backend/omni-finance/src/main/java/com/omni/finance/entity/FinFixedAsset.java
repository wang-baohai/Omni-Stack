package com.omni.finance.entity;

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
 * 固定资产子账。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_fixed_asset")
public class FinFixedAsset extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long ledgerId;
    private Long assetRefId;
    private String assetNo;
    private String assetName;
    private String categoryCode;
    private BigDecimal originalCost;
    private BigDecimal residualValue;
    private Integer usefulLifeMonths;
    private LocalDate startDate;
    private BigDecimal accumulatedDepreciation;
    private BigDecimal netValue;
    private String sourceType;
    private String sourceActionId;
    private LocalDate capitalizedDate;
    private LocalDate openingDate;
    private Long voucherId;
    private String status;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
