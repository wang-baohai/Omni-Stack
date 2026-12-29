package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * ULD 集装器基重变更留痕日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_uld_base_weight_log")
public class PrcUldBaseWeightLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** ULD 基重记录 ID */
    private Long uldBaseWeightId;

    /** 板箱类型 */
    private String uldType;

    /** 适用机型 */
    private String actype;

    /** 变更前基重（kg） */
    private BigDecimal beforePivotWeight;

    /** 变更后基重（kg） */
    private BigDecimal afterPivotWeight;

    /** 变更前限重（kg） */
    private BigDecimal beforeMaxWeight;

    /** 变更后限重（kg） */
    private BigDecimal afterMaxWeight;

    /** 变更原因 */
    private String changeReason;

    /** 操作人 */
    private String operatorName;

    /** 操作时间 */
    private LocalDateTime operatedTime;
}
