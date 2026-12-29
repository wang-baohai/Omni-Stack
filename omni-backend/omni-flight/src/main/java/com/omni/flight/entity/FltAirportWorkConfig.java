package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 机场宵禁与作业时间窗配置实体（支持跨午夜 workStartTime > workEndTime）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_airport_work_config")
public class FltAirportWorkConfig extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 机场三字码 */
    private String airportCode;

    /** 限制类型（CURFEW / MAINTENANCE） */
    private String workType;

    /** 限制开始当地时间 */
    private LocalTime workStartTime;

    /** 限制结束当地时间 */
    private LocalTime workEndTime;

    /** 配置生效日期 */
    private LocalDate configStartDate;

    /** 配置失效日期（空表示长期） */
    private LocalDate configEndDate;

    /** 是否启用（1/0） */
    private Integer valid;

    /** 备注 */
    private String remark;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
