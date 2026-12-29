package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 考核量延期/减免/错账三类调整池实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_quota_relief")
public class PrcQuotaRelief extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String reliefNo;
    private String batchNo;
    private Long quotaId;
    private String reliefType;
    private String awbNo;
    private BigDecimal reliefWeight;
    private Integer extendDays;
    private String reason;
    private String status;
    @TableLogic private Integer deleted;
}
