package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 航季航线航权申请主表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_apply")
public class FltSeasonApply extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联航季 ID */
    private Long seasonId;

    /** 航季编码 */
    private String flightSession;

    /** 航班任务性质 */
    private String fltTaskType;

    /** 航线等级（LEVEL_1 / LEVEL_2） */
    private String fltLevel;

    /** 申请执飞机型 */
    private String fltAcTypes;

    /** 申请开始日期 */
    private LocalDate applyStartDate;

    /** 申请结束日期 */
    private LocalDate applyEndDate;

    /** 去程航班号 */
    private String depFlightNo;

    /** 去程周班期 */
    private String depFlightWeek;

    /** 回程航班号 */
    private String arrFlightNo;

    /** 回程周班期 */
    private String arrFlightWeek;

    /** 每周班次 */
    private Integer weekNum;

    /** 编排优先级 */
    private Integer planPriority;

    /** 航线串（如 PVG-LAX-PVG） */
    private String fltRoutName;

    /** 服务类型（F 全货机 / J 客机） */
    private String serviceType;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
