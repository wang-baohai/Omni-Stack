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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * WP-01 运力底座扩展 DTO：整航班物理/逻辑展开、班期引擎、多源接入、代码共享与 O&amp;D 单航线。
 *
 * @author Omni-Stack Team
 */
public final class FlightSsotDtos {

    private FlightSsotDtos() {
    }

    /** 整航班多段动态保存请求（自动按 C(n,2) 展开逻辑经停航段） */
    @Data
    public static class DynamicFlightUpsertRequest {
        @NotBlank
        @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank
        @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @Pattern(regexp = "^[NJBDXASZOT]$")
        private String flightType = "N";
        @Pattern(regexp = "^[PCT]$")
        private String loadType = "P";
        private Integer isSpa = 0;
        private Integer isManualLock = 1;
        @Size(max = 32)
        private String dataSource = "MANUAL";
        @Size(max = 500)
        private String remark;
        @NotEmpty(message = "至少包含一个物理航段")
        @Valid
        private List<DynamicFlightLegInput> physicalLegs;
    }

    /** 整航班中的单物理航段输入 */
    @Data
    public static class DynamicFlightLegInput {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @NotBlank
        @Size(max = 32)
        private String actype;
        @Size(max = 32)
        private String aircraftNo;
        @Pattern(regexp = "^[WN]?$")
        private String bodyType;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planArrTimeLc;
        @Pattern(regexp = "^(NORMAL|DELAYED|WARNING|DIVERTED|RETURNED|DEPARTED|ARRIVED|CANCEL)$")
        private String flightStatus = "NORMAL";
        private Integer isSharedLeg = 0;
        @Size(max = 255)
        private String shareFlightNos;
        @Size(max = 16)
        private String deptTerminal;
        @Size(max = 16)
        private String destTerminal;
        @Size(max = 500)
        private String remark;
    }

    /** 整航班聚合详情视图 */
    public record DynamicFlightDetailVO(
            Long flightId,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String oriAirportCode,
            String destAirportCode,
            String voyage,
            String actypeGroup,
            String flightType,
            String loadType,
            String di,
            String wholeStatus,
            Integer isSpa,
            Integer isManualLock,
            String dataSource,
            List<FlightDtos.DynamicLegVO> legs) {
    }

    /** 班期计划保存请求 */
    @Data
    public static class ScheduleSaveRequest {
        @NotBlank
        @Pattern(regexp = "^(OWN|SPA|RFS)$", message = "班期类型仅支持 OWN / SPA / RFS")
        private String schType = "OWN";
        @NotBlank
        @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank
        @Size(min = 1, max = 5)
        private String flightNo;
        @Pattern(regexp = "^[PCT]$")
        private String flightCategory = "P";
        @Size(max = 32)
        private String defaultAircraftNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate planStartDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate planEndDate;
        @NotBlank
        @Pattern(regexp = "^[1-7]{1,7}$", message = "周班期仅允许 1-7 数字")
        private String weekDays = "1234567";
        private Integer isAutoGenerate = 1;
        private Integer valid = 1;
        @Size(max = 500)
        private String remarks;
        @NotEmpty(message = "班期航段明细不能为空")
        @Valid
        private List<ScheduleLegInput> legs;
    }

    /** 班期航段输入 */
    @Data
    public static class ScheduleLegInput {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @NotBlank
        @Size(max = 32)
        private String actype;
        @NotNull
        @JsonFormat(pattern = "HH:mm:ss")
        private LocalTime stdTimeLc;
        @NotNull
        @JsonFormat(pattern = "HH:mm:ss")
        private LocalTime staTimeLc;
        @Min(-2)
        @Max(5)
        private Integer depDayOffset = 0;
        @Min(-2)
        @Max(5)
        private Integer arrDayOffset = 0;
        @Min(10)
        @Max(2880)
        private Integer durationMinutes;
    }

    /** 班期计划视图（含航段明细） */
    public record ScheduleVO(
            Long id,
            String schType,
            String carrierCode,
            String flightNo,
            String di,
            String flightCategory,
            String planVoyage,
            String actypeGroup,
            String defaultAircraftNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate planStartDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate planEndDate,
            String weekDays,
            Integer isAutoGenerate,
            Integer valid,
            String remarks,
            Integer version,
            List<ScheduleLegVO> legs) {
    }

    /** 班期航段视图 */
    public record ScheduleLegVO(
            Long id,
            Integer legSeq,
            String depAirportCode,
            String arrAirportCode,
            String di,
            String actype,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime stdTimeLc,
            @JsonFormat(pattern = "HH:mm:ss") LocalTime staTimeLc,
            Integer depDayOffset,
            Integer arrDayOffset,
            Integer durationMinutes) {
    }

    /** 班期批量执行生成动态航班请求 */
    @Data
    public static class ScheduleExecuteRequest {
        @Pattern(regexp = "^(OWN|SPA|RFS)?$")
        private String schType;
        @Size(max = 2)
        private String carrierCode;
        @Size(max = 5)
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
        /** 是否强制重建已存在但未人工锁定的航班 */
        private boolean reconstruct = false;
    }

    /** 单班执行结果明细 */
    public record ScheduleExecuteDetail(
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String voyage,
            String result,
            String reason) {
    }

    /** 班期批量执行汇总 */
    public record ScheduleExecuteResult(
            int totalNum,
            int successNum,
            int skipNum,
            int failNum,
            int createdLegs,
            int createdPayloads,
            List<ScheduleExecuteDetail> details) {
    }

    /** 外部多源标准航段入站契约（FOC/AOC/OTH/PLAN） */
    @Data
    public static class StandardFlightSegmentDTO {
        @NotBlank
        private String sourceSystem = "FOC";
        @NotBlank
        private String sourceSegmentId;
        @NotBlank
        @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank
        @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        private Integer serialNo = 1;
        private String legType = "PHYSICAL";
        private String seqNo = "12";
        @NotBlank
        private String actype;
        private String aircraftNo;
        private String bodyType;
        /** 支持 P/C/T */
        private String flightCategory;
        /** 支持 D/I/R/SI/SR，入库自动归一为 D/I */
        private String rawDi;
        private String flightStatus = "NORMAL";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planArrTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime estDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime estArrTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime realDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime realArrTimeLc;
        private String shareFlightNos;
        private String deptTerminal;
        private String destTerminal;
        private String delayReasonCode;
        private String delayReason;
        private String cancelReason;
        private String remark;
    }

    /** 多源接入处理结果 */
    public record IngestResultVO(
            String sourceSegmentId,
            String processStatus,
            Long dynamicLegId,
            String message) {
    }

    /** 代码共享配置保存请求 */
    @Data
    public static class CodeShareSaveRequest {
        @NotBlank
        @Size(max = 16)
        private String carrierFlightNo;
        @NotBlank
        @Size(max = 16)
        private String shareCarrierFlightNo;
        @NotBlank
        @Pattern(regexp = "^(FRONT|REAR)$")
        private String shareType = "FRONT";
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
        @Size(max = 500)
        private String remark;
    }

    /** O&amp;D 单航线覆盖刷新结果 */
    public record SingleRouteRefreshResult(
            int insertedCount,
            int updatedCount,
            int removedExpiredCount) {
    }
}
