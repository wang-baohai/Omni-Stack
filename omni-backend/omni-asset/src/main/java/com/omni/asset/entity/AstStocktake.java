package com.omni.asset.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 资产盘点。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ast_stocktake")
public class AstStocktake extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String stocktakeNo;
    private Long assetId;
    private String expectedStatus;
    private Integer actualFound;
    private String approvalStatus;
    private Long approvedBy;
    private LocalDateTime approvedTime;
    private String confirmedActionId;
    private LocalDateTime confirmedTime;
    private Long writeOffVoucherId;
    private String note;
    private String status;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
