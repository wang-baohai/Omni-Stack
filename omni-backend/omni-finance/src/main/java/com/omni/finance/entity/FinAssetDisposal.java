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
 * 资产处置财务记录。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_asset_disposal")
public class FinAssetDisposal extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long ledgerId;
    private Long fixedAssetId;
    private String disposalActionId;
    private BigDecimal proceeds;
    private BigDecimal netBookValue;
    private BigDecimal gainLoss;
    private Long voucherId;
    private String status;
    private LocalDate disposalDate;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
