package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 国内航班时刻结果主表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_flight_time")
public class FltSeasonFlightTime extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 航季编码 */
    private String flightSession;

    /** 承运人+航班号 */
    private String flightCarrierNo;

    /** 机型 */
    private String actype;

    /** 周班期 */
    private String fltWeek;

    /** 国内/国际/港澳（D/I/R） */
    private String dri;

    /** 客货分类（P/C） */
    private String flightCategory;

    /** 开始日期 */
    private LocalDate startDate;

    /** 结束日期 */
    private LocalDate endDate;

    /** 是否已确认归档（Y/N） */
    private String isConfirm;

    /** 记录来源（MANUAL/IMPORT） */
    private String recordType;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
