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
 * 机型最大业载模板实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_aircraft_payload_template")
public class FltAircraftPayloadTemplate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 机型代码（如 B77F / A359 / RFS） */
    private String actype;

    /** 始发站三字码（可空表示全航线通用） */
    private String depAirportCode;

    /** 目的站三字码（可空表示全航线通用） */
    private String arrAirportCode;

    /** 航班类别（C 货机 / P 客机） */
    private String flightCategory;

    /** 默认最大业载重量（kg） */
    private BigDecimal defaultMaxWeight;

    /** 默认最大体积（m3） */
    private BigDecimal defaultMaxVolume;

    /** 默认旅客数 */
    private Integer defaultPassengerNum;

    /** 默认行李重量（kg） */
    private BigDecimal defaultBaggageWeight;

    /** 默认行李体积（m3） */
    private BigDecimal defaultBaggageVolume;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
