package com.omni.flight.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * WP-03 闭环航线、航季运力池、机队维修与 5 模式周/月甘特图网络运力编排 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class FlightPlanningDtos {

    private FlightPlanningDtos() {
    }

    /** 闭环航线单段定义 */
    @Data
    public static class LoopLegItem {
        @NotBlank private String flightNo;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String depAirport;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String arrAirport;
        @NotBlank @Pattern(regexp = "^[1-7]{1,7}$") private String fltWeek;
    }

    /** 闭环航线保存请求（2~6 段首尾闭环） */
    @Data
    public static class LoopRouteSaveRequest {
        @NotBlank private String flightSession;
        @NotBlank private String loopCode;
        @Pattern(regexp = "^(US|EU|HKT|JK|SA|CN)$") private String regionCode = "US";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
        @NotEmpty @Valid private List<LoopLegItem> legs;
    }

    /** 运力池航段经停输入 */
    @Data
    public static class PoolStopLegInput {
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String depAirport;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String arrAirport;
        @NotNull @JsonFormat(pattern = "HH:mm:ss") private LocalTime depTimeBj;
        @NotNull @JsonFormat(pattern = "HH:mm:ss") private LocalTime arrTimeBj;
        private Integer depDayOffset = 0;
        private Integer arrDayOffset = 0;
    }

    /** 航季运力池计划保存请求 */
    @Data
    public static class PoolPlanSaveRequest {
        @NotBlank private String flightSession;
        @NotBlank private String flightCarrierNo;
        @NotBlank private String actype;
        @Pattern(regexp = "^(US|EU|HKT|JK|SA|CN)$") private String regionCode = "US";
        @NotBlank @Pattern(regexp = "^[1-7]{1,7}$") private String fltWeekBj;
        private String dri = "I";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
        @NotEmpty @Valid private List<PoolStopLegInput> stops;
    }

    /** 运力池日期/周班期拆分请求 */
    @Data
    public static class PoolPlanSplitRequest {
        @NotNull private Long planId;
        /** 按日期拆分的分割点（splitDate 必填） */
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate splitDate;
        /** 按周班期拆分的目标周班期集合 */
        private List<String> targetWeeks;
    }

    /** 机队保存请求 */
    @Data
    public static class CapacityAircraftSaveRequest {
        @NotBlank private String acNo;
        @NotBlank private String acType;
        @Min(1) private Integer planPriority = 1;
        private Integer isValid = 1;
        @Min(1) @Max(24) private Integer maxDayHours = 18;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String defaultAirport = "PVG";
        private String remarks;
    }

    /** 飞机维修计划保存请求 */
    @Data
    public static class AircraftMaintenanceSaveRequest {
        @NotBlank private String acNo;
        @NotBlank private String maintenanceType = "A";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime startTime;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime endTime;
        private String dataSource = "MANUAL";
        private String dNo;
        private String remarks;
    }

    /** 5 模式网络运力甘特图编排请求 */
    @Data
    public static class CapacityScheduleRequest {
        @NotBlank private String flightSession;
        @NotBlank @Pattern(regexp = "^(WEEKLY|MONTHLY)$") private String planType = "WEEKLY";
        /** BASIC_GREEDY / YEAR_TARGET / ROUTE_PRIORITY / WEEKLY_PREDICT / MONTHLY_ROLLING */
        @NotBlank @Pattern(regexp = "^(BASIC_GREEDY|YEAR_TARGET|ROUTE_PRIORITY|WEEKLY_PREDICT|MONTHLY_ROLLING)$")
        private String scheduleMode = "ROUTE_PRIORITY";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate startDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate endDate;
        /** 预测模式允许额外生成的虚拟飞机数量 */
        @Min(0) @Max(10) private Integer predictVirtualAircraftNum = 0;
    }

    /** 甘特图单航段条目 */
    @Data
    public static class GanttFlightItem {
        private String acNo;
        private String acType;
        private String carrierCode;
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate flightDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate flightSegDate;
        private String depAirportCode;
        private String arrAirportCode;
        private String dri;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime depTimeBj;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime arrTimeBj;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime depTimeUtc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime arrTimeUtc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime depTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime arrTimeLc;
        private Integer serialNo = 1;
        private String flightLoopInfo;
        private String fltRoute;
        private String regionCode;
        private boolean predict;
    }

    /** 甘特图单飞机轨道汇总 */
    public record GanttAircraftRowVO(
            String acNo,
            String acType,
            boolean virtualAircraft,
            int maxDayHours,
            String utilizationPct,
            List<GanttFlightItem> flights,
            List<MaintenanceBlockVO> maintenanceBlocks) {
    }

    /** 维修黑窗块 */
    public record MaintenanceBlockVO(
            String acNo,
            String maintenanceType,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            String remarks) {
    }

    /** 甘特图自动编排结果 */
    public record CapacityScheduleResultVO(
            String flightSession,
            String planType,
            String scheduleMode,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            int totalGroups,
            int assignedGroups,
            int unassignedGroups,
            List<GanttAircraftRowVO> aircraftRows,
            List<GanttFlightItem> unassignedFlights) {
    }

    /** 交互式拖拽单航班环校验请求 */
    @Data
    public static class DragValidateRequest {
        @NotBlank private String targetAcNo;
        @NotEmpty @Valid private List<GanttFlightItem> groupLegs;
        private List<GanttFlightItem> existingAircraftFlights;
    }

    /** 拖拽校验响应 */
    public record DragValidateResultVO(boolean valid, String conflictReason) {
    }

    /** 保存/发布编排计划请求 */
    @Data
    public static class CapacityPlanSaveRequest {
        private Long planId;
        @NotBlank private String planName;
        @NotBlank @Pattern(regexp = "^(WEEKLY|MONTHLY)$") private String planType = "WEEKLY";
        @NotBlank private String planSeason;
        private String scheduleMode = "ROUTE_PRIORITY";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate planStartDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate planEndDate;
        private int totalFlight;
        @NotEmpty @Valid private List<GanttFlightItem> flights;
    }

    /** 发布结果汇总 */
    public record CapacityPlanPublishResultVO(
            Long planId,
            String planNo,
            int planVersion,
            int totalPublishedFlights,
            int timeAdjustedCount,
            int recoveredCount,
            int cancelledCount,
            int syncedDynamicLegs) {
    }
}
