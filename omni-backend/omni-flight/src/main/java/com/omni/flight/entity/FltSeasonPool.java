package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 展开后的每日航段池实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_pool")
public class FltSeasonPool extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long planId;
    private String flightSession;
    private String regionCode;
    private String fltRoute;
    private Integer fltWeek;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private LocalDate flightSegDate;
    private String actype;
    private String depAirportCode;
    private String arrAirportCode;
    private LocalDateTime depTimeBj;
    private LocalDateTime arrTimeBj;
    private LocalDateTime depTimeUtc;
    private LocalDateTime arrTimeUtc;
    private LocalDateTime depTimeLc;
    private LocalDateTime arrTimeLc;
    private String dri;
    private Integer serialNo;
    private String poolPlanGroupKey;
    @TableLogic private Integer deleted;
}
