package com.omni.flight.message;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 标准 IATA SSIM / SCR 时刻报文结构化模型。
 *
 * @author Omni-Stack Team
 */
@Data
public class SsimScrMessage {

    /** 报文类型（SHL / SAL / SCR / SRD / SSIM / SMA 等） */
    private String messageType;

    /** 航季编码（如 W26 / S26） */
    private String season;

    /** 报文日期（解析自 ddMMM） */
    private LocalDate messageDate;

    /** 协调机场三字码 */
    private String airport;

    /** 航线时刻明细行 */
    private List<FlightLine> flightLines = new ArrayList<>();

    /** 尾注行（SI / GI） */
    private List<String> footnotes = new ArrayList<>();

    /** 行级容错错误列表 */
    private List<String> parseErrors = new ArrayList<>();

    /** 单条时刻报文航线行 */
    @Data
    public static class FlightLine {
        /** 原始行号（1 基） */
        private int lineNo;
        /** IATA 14 动作码（N/C/R/H/K/D/A/O/P/T/U/W/X/Z） */
        private String actionType;
        /** 到港航班号（可空） */
        private String firstFltNo;
        /** 到港服务类型（默认 F） */
        private String firstFltType = "F";
        /** 离港航班号（可空） */
        private String secondFltNo;
        /** 离港服务类型（默认 F） */
        private String secondFltType = "F";
        /** 开始日期 */
        private LocalDate startDate;
        /** 结束日期 */
        private LocalDate endDate;
        /** 压缩周班期（如 1357） */
        private String fltWeek;
        /** 座位数（货机 000） */
        private String seatNum = "000";
        /** IATA 机型代码（如 77X / 359） */
        private String fltAcType;
        /** 前站机场串（如 PVG 或 PEK-PVG） */
        private String preAirports;
        /** 到港时刻 UTC */
        private LocalTime arrTimeUtc;
        /** 后站机场串 */
        private String nextAirports;
        /** 离港时刻 UTC */
        private LocalTime depTimeUtc;
        /** 过夜跨天数 */
        private int overDay;
        /** 行尾备注（/.../） */
        private String remark;
        /** 报文原文行 */
        private String rawLine;
    }
}
