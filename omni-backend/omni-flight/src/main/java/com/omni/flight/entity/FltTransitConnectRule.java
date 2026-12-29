package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalTime;

/**
 * 中转衔接时间规则实体（支持货物类型、进港时段与绝对/相对衔接模式）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_transit_connect_rule")
public class FltTransitConnectRule extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 中转机场三字码 */
    private String airportCode;

    /** 进港航段国际国内（D / I / A 通配） */
    private String inDi;

    /** 出港航段国际国内（D / I / A 通配） */
    private String outDi;

    /** 货物类型（*** 通配 / BULK 散货 / ULD 板箱） */
    private String cargoType;

    /** 进港起始时刻（为空视为 00:00） */
    private LocalTime inTimeFrom;

    /** 进港截止时刻（为空视为 23:59） */
    private LocalTime inTimeTo;

    /** 衔接模式（0 绝对时刻+跨天 / 1 相对分钟数） */
    private String connectType;

    /** 绝对衔接出港时刻（connectType=0） */
    private LocalTime connectTime;

    /** 绝对衔接跨天数（connectType=0） */
    private Integer dayInterval;

    /** 最小中转衔接分钟数（connectType=1） */
    private Integer minConnectMinutes;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
