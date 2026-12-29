package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 航班业载数据实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_payload")
public class FltPayload extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联航班动态航段 ID */
    private Long dynamicLegId;

    /** 最大业载重量（kg） */
    private BigDecimal maxWeight;

    /** 最大可用体积（m3） */
    private BigDecimal maxVolume;

    /** 旅客人数 */
    private Integer passengerNum;

    /** 行李重量（kg） */
    private BigDecimal baggageWeight;

    /** 行李体积（m3） */
    private BigDecimal baggageVolume;

    /** 数据来源（PAYLOAD_INFO / SHARED_AIRPORT / TEMPLATE） */
    private String sourceType;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
