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
 * 批次谱系。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_batch_genealogy")
public class ManufacturingBatchGenealogy extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long workOrderId;
    private Long completionId;
    private String fgBatchNo;
    private String componentSkuCode;
    private String componentBatchNo;
    private Long componentBatchId;
    private BigDecimal consumedQty;
    private Long issueMovementId;
    private Long issueAllocationId;
    private BigDecimal issuedQty;
    private String returnSources;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
