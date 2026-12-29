package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 境外航站 SCR 时刻协调主表实体（支持操作态 IS_VERSION=N 与确认快照 IS_VERSION=Y 双轨版本）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_airport_scr")
public class FltSeasonAirportScr extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 航季编码 */
    private String flightSession;

    /** SCR 类型（SHL / SAL / SRD / HDB / KPL） */
    private String scrType;

    /** 协调机场三字码 */
    private String scrAirport;

    /** 发送状态（UNSENT / SENT / RECEIPTED） */
    private String status;

    /** IATA SCR 动作码（N/C/R/H/K/D/A/O/P/T/U/W/X/Z） */
    private String scrActionType;

    /** 到港航班号 */
    private String firstFltNo;

    /** 到港服务类型 */
    private String firstFltType;

    /** 离港航班号 */
    private String secondFltNo;

    /** 离港服务类型 */
    private String secondFltType;

    /** 开始日期 */
    private LocalDate startDate;

    /** 结束日期 */
    private LocalDate endDate;

    /** UTC 周班期 */
    private String fltWeekUtc;

    /** 北京时间周班期 */
    private String fltWeekBj;

    /** 当地周班期 */
    private String fltWeekLc;

    /** 座位数（货机默认 000） */
    private String seatNum;

    /** IATA 机型代码 */
    private String fltAcType;

    /** 前站机场串 */
    private String preAirports;

    /** 到港时刻 UTC */
    private LocalTime arrTimeUtc;

    /** 到港时刻 LC */
    private LocalTime arrTimeLc;

    /** 到港时刻 BJ */
    private LocalTime arrTimeBj;

    /** 后站机场串 */
    private String nextAirports;

    /** 离港时刻 UTC */
    private LocalTime depTimeUtc;

    /** 离港时刻 LC */
    private LocalTime depTimeLc;

    /** 离港时刻 BJ */
    private LocalTime depTimeBj;

    /** 过夜跨天数 */
    private Integer overDay;

    /** 历史执行率%（HDB>=80%） */
    private BigDecimal actionRate;

    /** 来源类型（MANUAL / IMPORT / FROM_SAL / FROM_SRD / FROM_HDB） */
    private String recordType;

    /** 备注 */
    private String remark;

    /** 最近发送时间 */
    private LocalDateTime lastSendTime;

    /** 预生成的 C+R 变更报文行 */
    private String lastSendInfo;

    /** 双轨标志（N 操作态 / Y 确认版本快照） */
    private String isVersion;

    /** 快照版本 ID */
    private Long versionId;

    /** 快照版本号 */
    private String versionNo;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
