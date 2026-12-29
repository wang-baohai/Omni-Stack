package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 航季运力池计划实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_pool_plan")
public class FltSeasonPoolPlan extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String flightSession;
    private String flightCarrierNo;
    private String actype;
    private String regionCode;
    private String fltWeekBj;
    private String fltWeekUtc;
    private String fltWeekLc;
    private String dri;
    private String fltRoute;
    private LocalDate startDate;
    private LocalDate endDate;
    private String stopsJson;
    private String isConfirm;
    private String isImportWarn;
    private String warnRemark;
    private Integer updateVersion;
    @TableLogic private Integer deleted;
}
