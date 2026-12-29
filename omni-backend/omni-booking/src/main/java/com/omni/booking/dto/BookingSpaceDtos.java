package com.omni.booking.dto;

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
import java.util.List;

/**
 * WP-04 规则配置、业务开关、预设销售开关与航班舱位初始化 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingSpaceDtos {

    private BookingSpaceDtos() {
    }

    /** 6 大运行开关常量键 */
    public static final String FLAG_FLIGHT_DEP_SS = "SPC_BOOKING_FLIGHT_DEP_SS";
    public static final String FLAG_SALES_POLICY_EXTERNAL = "SPC_BOOKING_SALES_POLICY_EXTERNAL_VALIDATION";
    public static final String FLAG_TICKET_SKIP = "SPC_AGENT_TICKET_SKIP_VALIDATION";
    public static final String FLAG_TICKET_USE_INTERNAL = "SPC_AGENT_TICKET_USE_INTERNAL";
    public static final String FLAG_CHANGE_SKIP_WORKFLOW = "SPC_BOOKING_CHANGE_TRIGGER_WORKFLOW";
    public static final String FLAG_CHANGE_DIRECT_APPROVE = "SPC_BOOKING_ENABLE_WORKFLOW_APPROVAL";

    /** 业务开关切换请求 */
    @Data
    public static class ConfigFlagToggleRequest {
        @NotBlank
        private String flagKey;
        @NotNull
        private Boolean enabled;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Size(max = 500)
        private String description;
    }

    /** 禁运规则保存请求 */
    @Data
    public static class EmbargoRuleSaveRequest {
        @NotBlank
        @Size(max = 120)
        private String ruleName;
        private String airportCodes;
        private String carrierCode;
        private String flightNo;
        private String actype;
        private String aircraftNo;
        private String commodityCode;
        private String sphcd;
        private String applySplGroupCode;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @NotBlank
        @Size(max = 500)
        private String reason;
        @Size(max = 500)
        private String embargoMessage;
        @Pattern(regexp = "^(ENABLED|DISABLED)$")
        private String status = "ENABLED";
    }

    /** 禁运匹配查询 */
    @Data
    public static class EmbargoMatchQuery {
        private List<String> airportCodes;
        private String carrierCode;
        private String flightNo;
        private String actype;
        private String aircraftNo;
        private String commodityCode;
        private String sphcd;
        private LocalDate flightDate;
    }

    /** 包舱配置保存请求 */
    @Data
    public static class CharterCabinSaveRequest {
        @NotBlank
        @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank
        @Size(max = 5)
        private String flightNo;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @NotBlank
        @Size(max = 100)
        private String charterCompany;
        private Long companyId;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(ENABLED|DISABLED)$")
        private String status = "ENABLED";
    }

    /** 自动批复规则保存请求 */
    @Data
    public static class ApproveRuleSaveRequest {
        @NotBlank
        @Pattern(regexp = "^(AGREEMENT|AIRPORT)$")
        private String ruleType;
        private String customerLevel;
        @Min(1)
        @Max(99)
        private Integer priority = 5;
        private String depAirportCode;
        private String arrAirportCode;
        private String routeCode;
        private String flightNo;
        @Pattern(regexp = "^[CP]?$")
        private String flightCategory;
        private String actype;
        private String salesPolicyCode;
        @Pattern(regexp = "^(AND|OR|NOT)?$")
        private String sphRule;
        private String sph;
        private String minWeight;
        private String remainWeight;
        private Integer remainWeightRate;
        private String dayLimit = "N";
        private String periodLimit = "N";
        private Integer dayLimitWeightRate = 0;
        private Integer dayLimitVolumeRate = 0;
        private Integer periodLimitWeightRate = 0;
        private Integer periodLimitVolumeRate = 0;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        private String di;
        private String approveResult = "SS";
        private String remarks;
        @Pattern(regexp = "^(ENABLED|DISABLED)$")
        private String status = "ENABLED";
    }

    /** 航站自动批舱细则保存请求 */
    @Data
    public static class AutoConfirmRuleSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        private String arrAirportCode;
        private String applyFlightNo;
        private String excludeFlightNo;
        private String applySplCode;
        private String applyCommodityCode;
        private String salesPolicyCode;
        private String participantAgentCode;
        private String productCode;
        @Min(1)
        @Max(99)
        private Integer priority = 5;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        private String remark;
        @Pattern(regexp = "^(ENABLED|DISABLED)$")
        private String status = "ENABLED";
    }

    /** 预设销售开关明细项 */
    @Data
    public static class PresetSpSwitchDetailItem {
        @NotBlank
        private String salesPolicyCode;
        @Pattern(regexp = "^(OPEN|CLOSED)$")
        private String saleStatus = "OPEN";
        private Integer saleStartHours;
        private Integer bookingBeginDays;
    }

    /** 预设销售开关保存请求 */
    @Data
    public static class PresetSpSwitchSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        private String arrAirportCode;
        @NotBlank
        private String carrierCodes;
        private String flightNo;
        private String weekdays = "1,2,3,4,5,6,7";
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        @Pattern(regexp = "^(112|SPA)$")
        private String applyType = "112";
        @Pattern(regexp = "^[DI]$")
        private String di = "D";
        @NotEmpty
        @Valid
        private List<PresetSpSwitchDetailItem> details;
    }

    /** 预设销售开关聚合视图 */
    public record PresetSpSwitchVO(
            Long id,
            String switchNo,
            String depAirportCode,
            String arrAirportCode,
            String carrierCodes,
            String flightNo,
            String weekdays,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate effectiveDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate expireDate,
            String applyType,
            String di,
            String status,
            String processInstanceId,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime approvedTime,
            List<PresetSpSwitchDetailVO> details) {
    }

    /** 预设销售开关明细视图 */
    public record PresetSpSwitchDetailVO(
            Long id,
            String salesPolicyCode,
            String saleStatus,
            Integer saleStartHours,
            Integer bookingBeginDays) {
    }

    /** 人工重建航班舱位请求 */
    @Data
    public static class ManualRebuildFlightRequest {
        @NotBlank
        private String carrierCode;
        @NotBlank
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String depAirportCode;
    }

    /** 人工重建航站舱位请求 */
    @Data
    public static class ManualRebuildAirportRequest {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
    }

    /** 舱位初始化统计结果 */
    public record FlightInitResult(
            String batchNo,
            String triggerMode,
            int totalCount,
            int handledCount,
            int createdCount,
            int updatedCount,
            int ignoredCount,
            int failedCount,
            String status,
            String remark) {
    }

    /** 可售每日航班分页视图 */
    public record DailyFlightQuotaVO(
            Long flightQuotaId,
            Long dynamicLegId,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            String actype,
            String flightCategory,
            String di,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planDepTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planArrTimeLc,
            String maxWeight,
            String maxVolume,
            List<String> openSalesPolicies,
            String status) {
    }

    /** 多航段可售销售政策查询请求 */
    @Data
    public static class RouteSalesPolicyQuery {
        @NotEmpty
        private List<@NotNull Long> flightQuotaIds;
        @NotBlank
        private String origin;
        @NotBlank
        private String dest;
        @NotBlank
        @Pattern(regexp = "^[DI]$")
        private String di;
        private String agentSixCode;
        private String vipCode;
        private String productCode;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
    }
}
