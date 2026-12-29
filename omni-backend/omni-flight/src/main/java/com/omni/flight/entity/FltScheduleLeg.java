package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalTime;

/**
 * 班期计划航段明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_schedule_leg")
public class FltScheduleLeg extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联班期计划主表 ID */
    private Long scheduleId;

    /** 航段序号（1 起递增） */
    private Integer legSeq;

    /** 出发机场三字码 */
    private String depAirportCode;

    /** 到达机场三字码 */
    private String arrAirportCode;

    /** 国内 D / 国际 I */
    private String di;

    /** 机型代码 */
    private String actype;

    /** 计划起飞当地时间 */
    private LocalTime stdTimeLc;

    /** 计划到达当地时间 */
    private LocalTime staTimeLc;

    /** 起飞相对航班日期偏移天数 */
    private Integer depDayOffset;

    /** 到达相对航班日期偏移天数 */
    private Integer arrDayOffset;

    /** 预计飞行时长（分钟，可选辅助） */
    private Integer durationMinutes;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
