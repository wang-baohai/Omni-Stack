package com.omni.flight.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * WP-02 机型货舱门物理约束、航季航权、国内时刻、境外 SCR/SSIM 与 80% 执行率 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class FlightSeasonScrDtos {

    private FlightSeasonScrDtos() {
    }

    /** 机型物理约束保存请求 */
    @Data
    public static class ActypeSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String actypeCode;
        @Size(max = 120)
        private String actypeDescription;
        @Size(max = 16)
        private String iataActypeCode;
        @Pattern(regexp = "^[WN]$")
        private String bodyType = "W";
        private List<String> applyUlds;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxVolume;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxPayload;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal bulkMaxWeight;
        @Min(0) private Integer udp = 0;
        @Min(0) private Integer mdp = 0;
        @Min(0) private Integer ldp = 0;
        @Min(0) private Integer ldc = 0;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** 货舱舱门输入 */
    @Data
    public static class CabinDoorInput {
        @NotBlank @Size(max = 32) private String doorCode;
        @Size(max = 64) private String doorName;
        @NotNull @Min(1) @Max(2000) private Integer doorWidthCm;
        @NotNull @Min(1) @Max(2000) private Integer doorHeightCm;
    }

    /** 货舱约束保存请求（强约束至少 1 个舱门） */
    @Data
    public static class ActypeCabinSaveRequest {
        @NotNull private Long actypeId;
        @NotBlank @Size(max = 32) private String cabinType;
        private List<String> applyUlds;
        @Min(0) private Integer uldNumber = 0;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxVolume;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxPayload;
        private Integer floorAffordability;
        @Size(max = 1000) private String loadLimit;
        @Size(max = 500) private String temperatureCondition;
        @Size(max = 500) private String remark;
        @NotEmpty(message = "每个货舱必须至少配置一个舱门")
        @Valid
        private List<CabinDoorInput> doors;
    }

    /** 货舱详情视图（含舱门列表） */
    public record ActypeCabinVO(
            Long id,
            Long actypeId,
            String actypeCode,
            String cabinType,
            List<String> applyUlds,
            Integer uldNumber,
            String maxVolume,
            String maxPayload,
            Integer floorAffordability,
            String loadLimit,
            String temperatureCondition,
            String remark,
            List<CabinDoorVO> doors) {
    }

    /** 舱门视图 */
    public record CabinDoorVO(Long id, String doorCode, String doorName, Integer doorWidthCm, Integer doorHeightCm) {
    }

    /** 机型物理约束完整视图（含内部契约供超限货物校核） */
    public record ActypeConstraintVO(
            Long id,
            String actypeCode,
            String actypeDescription,
            String iataActypeCode,
            String bodyType,
            List<String> applyUlds,
            String maxVolume,
            String maxPayload,
            String bulkMaxWeight,
            Integer udp,
            Integer mdp,
            Integer ldp,
            Integer ldc,
            Integer maxDoorWidthCm,
            Integer maxDoorHeightCm,
            Integer maxFloorAffordability,
            List<ActypeCabinVO> cabins) {
    }

    /** 机场宵禁与作业时间窗保存请求 */
    @Data
    public static class AirportWorkConfigSaveRequest {
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String airportCode;
        @NotBlank @Pattern(regexp = "^(CURFEW|MAINTENANCE)$") private String workType = "CURFEW";
        @NotNull @JsonFormat(pattern = "HH:mm:ss") private LocalTime workStartTime;
        @NotNull @JsonFormat(pattern = "HH:mm:ss") private LocalTime workEndTime;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate configStartDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate configEndDate;
        private Integer valid = 1;
        @Size(max = 500) private String remark;
    }

    /** IATA 航季保存请求 */
    @Data
    public static class SeasonSaveRequest {
        @NotBlank @Pattern(regexp = "^[SW]$") private String seaType;
        @NotNull @Min(2020) @Max(2099) private Integer seaYear;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
        @Size(max = 500) private String remarks;
    }

    /** 航权经停时刻输入 */
    @Data
    public static class SeasonApplyTimeInput {
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String airportCode;
        @NotBlank @Pattern(regexp = "^[STEV]$") private String transType;
        @JsonFormat(pattern = "HH:mm:ss") private LocalTime deptTime;
        @JsonFormat(pattern = "HH:mm:ss") private LocalTime arrTime;
        private Integer ioADay = 0;
        private Integer ioDDay = 0;
    }

    /** 航权申请保存请求 */
    @Data
    public static class SeasonApplySaveRequest {
        @NotBlank private String flightSession;
        private String fltTaskType = "CARGO_REGULAR";
        private String fltLevel = "LEVEL_1";
        private String fltAcTypes;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate applyStartDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate applyEndDate;
        @NotBlank private String depFlightNo;
        @NotBlank @Pattern(regexp = "^[1-7]{1,7}$") private String depFlightWeek;
        private String arrFlightNo;
        private String arrFlightWeek;
        private Integer planPriority = 1;
        @NotBlank private String fltRoutName;
        private String serviceType = "F";
        @Valid private List<SeasonApplyTimeInput> times;
    }

    /** 国内时刻航段输入 */
    @Data
    public static class DomesticTimeDetailInput {
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String depAirportCode;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String arrAirportCode;
        @NotNull @JsonFormat(pattern = "HH:mm:ss") private LocalTime stdTimeBjs;
        @NotNull @JsonFormat(pattern = "HH:mm:ss") private LocalTime staTimeBjs;
        private Integer isCross = 0;
    }

    /** 国内时刻保存请求 */
    @Data
    public static class DomesticFlightTimeSaveRequest {
        @NotBlank private String flightSession;
        @NotBlank private String flightCarrierNo;
        @NotBlank private String actype;
        @NotBlank @Pattern(regexp = "^[1-7]{1,7}$") private String fltWeek;
        private String dri = "D";
        private String flightCategory = "P";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
        @NotEmpty @Valid private List<DomesticTimeDetailInput> details;
    }

    /** 境外 SCR 记录保存请求 */
    @Data
    public static class AirportScrSaveRequest {
        @NotBlank private String flightSession;
        @NotBlank @Pattern(regexp = "^(SHL|SAL|SRD|HDB|KPL)$") private String scrType;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String scrAirport;
        @Pattern(regexp = "^[ACDHKNOPRTUWXZ]$") private String scrActionType = "N";
        private String firstFltNo;
        private String firstFltType = "F";
        private String secondFltNo;
        private String secondFltType = "F";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
        @NotBlank @Pattern(regexp = "^[1-7]{1,7}$") private String fltWeekUtc;
        private String seatNum = "000";
        @NotBlank private String fltAcType;
        private String preAirports;
        @JsonFormat(pattern = "HH:mm:ss") private LocalTime arrTimeUtc;
        private String nextAirports;
        @JsonFormat(pattern = "HH:mm:ss") private LocalTime depTimeUtc;
        private Integer overDay = 0;
        private BigDecimal actionRate;
        private String remark;
    }

    /** SCR 视图（携带 SAL vs 最新 SHL 差异红标） */
    public record AirportScrVO(
            Long id,
            String flightSession,
            String scrType,
            String scrAirport,
            String status,
            String scrActionType,
            String firstFltNo,
            String firstFltType,
            String secondFltNo,
            String secondFltType,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            String fltWeekUtc,
            String fltWeekBj,
            String fltWeekLc,
            String seatNum,
            String fltAcType,
            String preAirports,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime arrTimeUtc,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime arrTimeLc,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime arrTimeBj,
            String nextAirports,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime depTimeUtc,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime depTimeLc,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime depTimeBj,
            Integer overDay,
            String actionRate,
            String remark,
            String lastSendInfo,
            String isVersion,
            String versionNo,
            boolean shlDiff,
            String shlDiffFields) {
    }

    /** SSIM/SCR 报文解析请求 */
    @Data
    public static class ScrParseRequest {
        @NotBlank private String scrType;
        @NotBlank private String rawMessage;
        private boolean saveToDb = false;
    }

    /** SCR 报文预览/发送请求 */
    @Data
    public static class ScrSendRequest {
        @NotBlank private String flightSession;
        @NotBlank private String scrType;
        @NotBlank private String scrAirport;
        private List<Long> scrIds;
    }

    /** SCR 按周班期拆分请求 */
    @Data
    public static class ScrSplitWeekRequest {
        @NotNull private Long scrId;
        @NotEmpty private List<@Pattern(regexp = "^[1-7]{1,7}$") String> targetWeeks;
    }

    /** 三口径 80% 时刻执行率查询请求 */
    @Data
    public static class ExecutionRateQueryRequest {
        @NotBlank private String flightSession;
        @NotBlank private String flightCarrierNo;
        @NotBlank @Pattern(regexp = "^(DOMESTIC|INTERNATIONAL|TRAFFIC_RIGHT)$")
        private String rateType = "INTERNATIONAL";
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
    }

    /** 单周几执行率明细 */
    public record WeekdayExecutionRateVO(
            int weekday,
            int plannedNum,
            int executedNum,
            String executionRate,
            String complianceLevel) {
    }

    /** 时刻执行率汇总响应 */
    public record ExecutionRateResultVO(
            String flightSession,
            String flightCarrierNo,
            String rateType,
            int totalPlanned,
            int totalExecuted,
            String overallRate,
            String complianceLevel,
            List<WeekdayExecutionRateVO> weekdayDetails,
            Map<String, Object> meta) {
    }
}
