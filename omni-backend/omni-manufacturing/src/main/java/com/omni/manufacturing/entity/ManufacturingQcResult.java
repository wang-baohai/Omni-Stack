package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 完工质检结果。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_qc_result")
public class ManufacturingQcResult extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private BigDecimal inspectedQty;
    private BigDecimal passedQty;
    private BigDecimal failedQty;
    private String disposition;
    private String batchNo;
    private String inspector;
    private Long inspectorUserId;
    private String remark;
    private String sourceActionId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
