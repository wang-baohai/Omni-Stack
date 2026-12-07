package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 库存批次。
 *
 * @author Omni-Stack Team
 */
@Data
@TableName("inv_batch")
public class InvBatch implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String legalEntityCode;
    private Long warehouseId;
    private String skuCode;
    private String batchNo;
    private BigDecimal quantity;
    private BigDecimal value;
    private LocalDate expiryDate;
    private String qualityStatus;
    private String sourceActionId;
    private String sourceDocumentId;
    private String status;

    @Version
    private Integer version;

    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private String createBy;
    private String updateBy;
}
