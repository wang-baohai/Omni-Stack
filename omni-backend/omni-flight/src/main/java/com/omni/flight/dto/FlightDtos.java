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
import java.time.LocalDateTime;
import java.util.List;

/**
 * 运力与航班服务请求与响应 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class FlightDtos {

    private FlightDtos() {
    }

    /** 机场保存请求 */
    @Data
    public static class AirportSaveRequest {
        @NotBlank(message = "机场三字码不能为空")
        @Pattern(regexp = "^[A-Za-z]{3}$", message = "机场代码必须为3位字母")
        private String airportCode;
        @NotBlank(message = "机场名称不能为空")
        @Size(max = 120)
        private String airportName;
        @NotBlank(message = "城市三字码不能为空")
        @Pattern(regexp = "^[A-Za-z]{3}$", message = "城市代码必须为3位字母")
        private String cityCode;
        @NotBlank(message = "国家二字码不能为空")
        @Pattern(regexp = "^[A-Za-z]{2}$", message = "国家代码必须为2位字母")
        private String countryCode;
        @NotBlank(message = "国际国内标识不能为空")
        @Pattern(regexp = "^[DI]$", message = "DI 仅允许 D 或 I")
        private String di;
        @Size(max = 10)
        private String measUnit = "CM";
        @Size(max = 64)
        private String ianaTimezone = "Asia/Shanghai";
        @Min(-720)
        @Max(840)
        private Integer utcOffsetMinutes = 480;
        @Size(max = 4)
        private String icaoCode;
        @Size(max = 32)
        private String shortName;
        @Min(1)
        @Max(720)
        private Integer originSaleHours = 120;
        @Min(1)
        @Max(720)
        private Integer transferSaleHours = 168;
        @Min(1)
        @Max(720)
        private Integer interSaleHours = 336;
        @Pattern(regexp = "^(NORMAL|DISABLED)$", message = "状态非法")
        private String status = "NORMAL";
    }

    /** 共享航站保存请求 */
    @Data
    public static class ShareConfigSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String airportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String replaceAirportCode;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** RFS 卡班航线保存请求 */
    @Data
    public static class RfsRouteSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @Min(0)
        @Max(168)
        private Integer transHours = 4;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        private Integer requireAttachment = 1;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** 中转衔接规则保存请求（支持货物类型、进港时段与绝对/相对衔接模式） */
    @Data
    public static class TransitRuleSaveRequest {
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String airportCode;
        @NotBlank
        @Pattern(regexp = "^[DIA]$")
        private String inDi;
        @NotBlank
        @Pattern(regexp = "^[DIA]$")
        private String outDi;
        @Pattern(regexp = "^(\\*\\*\\*|BULK|ULD)$")
        private String cargoType = "***";
        @JsonFormat(pattern = "HH:mm:ss")
        private java.time.LocalTime inTimeFrom;
        @JsonFormat(pattern = "HH:mm:ss")
        private java.time.LocalTime inTimeTo;
        @Pattern(regexp = "^[01]$")
        private String connectType = "1";
        @JsonFormat(pattern = "HH:mm:ss")
        private java.time.LocalTime connectTime;
        @Min(0)
        @Max(7)
        private Integer dayInterval = 0;
        @Min(15)
        @Max(2880)
        private Integer minConnectMinutes = 120;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** 机型业载模板保存请求 */
    @Data
    public static class PayloadTemplateSaveRequest {
        @NotBlank
        @Size(max = 32)
        private String actype;
        @Size(max = 3)
        private String depAirportCode;
        @Size(max = 3)
        private String arrAirportCode;
        @Pattern(regexp = "^[CP]$")
        private String flightCategory = "P";
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal defaultMaxWeight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal defaultMaxVolume;
        private Integer defaultPassengerNum = 0;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal defaultBaggageWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal defaultBaggageVolume;
        @Pattern(regexp = "^(NORMAL|DISABLED)$")
        private String status = "NORMAL";
    }

    /** 航班动态航段保存/更新请求 */
    @Data
    public static class DynamicLegSaveRequest {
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
        @Min(1)
        @Max(9)
        private Integer serialNo = 1;
        @NotBlank
        @Size(max = 32)
        private String actype;
        @Size(max = 32)
        private String aircraftNo;
        @Pattern(regexp = "^[CPT]$")
        private String flightCategory = "P";
        @Pattern(regexp = "^(NORMAL|DELAYED|WARNING|DIVERTED|RETURNED|DEPARTED|ARRIVED|CANCEL)$")
        private String flightStatus = "NORMAL";
        @Pattern(regexp = "^[DI]$")
        private String di;
        @Pattern(regexp = "^(PHYSICAL|LOGICAL)$")
        private String legType = "PHYSICAL";
        @Size(max = 8)
        private String seqNo;
        @Pattern(regexp = "^[WN]?$")
        private String bodyType;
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
        private Integer isSharedLeg = 0;
        private Integer isManualLock;
        @Size(max = 255)
        private String shareFlightNos;
        @Size(max = 16)
        private String deptTerminal;
        @Size(max = 16)
        private String destTerminal;
        @Size(max = 32)
        private String delayReasonCode;
        @Size(max = 255)
        private String delayReason;
        @Size(max = 255)
        private String cancelReason;
        @Size(max = 32)
        private String dataSource;
        @Size(max = 500)
        private String remark;
        private Integer version;
    }

    /** 航班动态状态流转请求 */
    @Data
    public static class DynamicLegStatusRequest {
        @NotBlank
        @Pattern(regexp = "^(NORMAL|DELAYED|WARNING|DIVERTED|RETURNED|DEPARTED|ARRIVED|CANCEL)$")
        private String flightStatus;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime estDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime estArrTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime realDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime realArrTimeLc;
        @Size(max = 32)
        private String delayReasonCode;
        @Size(max = 255)
        private String delayReason;
        @Size(max = 255)
        private String cancelReason;
        @Size(max = 500)
        private String remark;
        private Integer version;
    }

    /** 航班业载保存请求 */
    @Data
    public static class PayloadSaveRequest {
        @NotNull
        private Long dynamicLegId;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal maxVolume;
        private Integer passengerNum = 0;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal baggageWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal baggageVolume;
        private String sourceType = "PAYLOAD_INFO";
    }

    /** 仿真排班生成请求 */
    @Data
    public static class GenerateScheduleRequest {
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @Min(1)
        @Max(60)
        private Integer days = 14;
    }

    /** 仿真排班生成结果 */
    public record GenerateScheduleResult(
            LocalDate startDate,
            int days,
            int createdLegs,
            int skippedLegs,
            int createdPayloads) {
    }

    /** 内部查询有效 RFS 卡班请求 */
    @Data
    public static class ActiveRfsQueryRequest {
        @NotNull
        private Long tenantId;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime earliestDepTime;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime latestDepTime;
    }

    /** 内部批量机场查询请求 */
    @Data
    public static class AirportBatchQueryRequest {
        @NotNull
        private Long tenantId;
        @NotEmpty
        private List<@NotBlank String> airportCodes;
    }

    /** 内部中转衔接校验航段项 */
    @Data
    public static class TransitLegItem {
        @NotBlank
        private String depAirportCode;
        @NotBlank
        private String arrAirportCode;
        @NotBlank
        private String di;
        /** 货物类型（*** / BULK / ULD） */
        private String cargoType;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planArrTimeLc;
    }

    /** 内部中转衔接校验请求 */
    @Data
    public static class TransitValidateRequest {
        @NotNull
        private Long tenantId;
        @NotEmpty
        @Valid
        private List<TransitLegItem> legs;
    }

    /** 中转衔接校验响应 */
    public record TransitValidateResult(
            boolean valid,
            String failedAirportCode,
            Long actualMinutes,
            Integer requiredMinutes,
            String message) {
    }

    /** 业载解析视图（十进制字符串输出） */
    public record PayloadResolveVO(
            Long dynamicLegId,
            String maxWeight,
            String maxVolume,
            Integer passengerNum,
            String baggageWeight,
            String baggageVolume,
            String sourceType) {
    }

    /** 航班动态航段视图 */
    public record DynamicLegVO(
            Long id,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            Integer serialNo,
            String actype,
            String aircraftNo,
            String flightCategory,
            String flightStatus,
            String di,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planDepTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planArrTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime estDepTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime estArrTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime realDepTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime realArrTimeLc,
            Integer isSharedLeg,
            String remark,
            Integer version,
            Long flightId,
            String legType,
            String seqNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate depFlightDateLc,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate arrFlightDateLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planDepTimeUtc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planArrTimeUtc,
            String depTimeZone,
            String arrTimeZone,
            String bodyType,
            Integer hasActypeChange,
            Integer isManualLock,
            String shareFlightNos,
            String dataSource) {

        /** 兼容既有 21 参数构造器 */
        public DynamicLegVO(Long id, String carrierCode, String flightNo, LocalDate flightDate,
                            String depAirportCode, String arrAirportCode, Integer serialNo,
                            String actype, String aircraftNo, String flightCategory, String flightStatus,
                            String di, LocalDateTime planDepTimeLc, LocalDateTime planArrTimeLc,
                            LocalDateTime estDepTimeLc, LocalDateTime estArrTimeLc,
                            LocalDateTime realDepTimeLc, LocalDateTime realArrTimeLc,
                            Integer isSharedLeg, String remark, Integer version) {
            this(id, carrierCode, flightNo, flightDate, depAirportCode, arrAirportCode, serialNo,
                    actype, aircraftNo, flightCategory, flightStatus, di,
                    planDepTimeLc, planArrTimeLc, estDepTimeLc, estArrTimeLc, realDepTimeLc, realArrTimeLc,
                    isSharedLeg, remark, version,
                    null, "PHYSICAL", "12",
                    planDepTimeLc != null ? planDepTimeLc.toLocalDate() : flightDate,
                    planArrTimeLc != null ? planArrTimeLc.toLocalDate() : flightDate,
                    null, null, "+0800", "+0800", null, 0, 0, null, "MANUAL");
        }
    }

    /** 机场视图 */
    public record AirportVO(
            Long id,
            String airportCode,
            String airportName,
            String cityCode,
            String countryCode,
            String di,
            String measUnit,
            Integer originSaleHours,
            Integer transferSaleHours,
            Integer interSaleHours,
            String status,
            String ianaTimezone,
            Integer utcOffsetMinutes,
            String icaoCode,
            String shortName) {

        /** 兼容既有 11 参数构造器 */
        public AirportVO(Long id, String airportCode, String airportName, String cityCode,
                         String countryCode, String di, String measUnit,
                         Integer originSaleHours, Integer transferSaleHours,
                         Integer interSaleHours, String status) {
            this(id, airportCode, airportName, cityCode, countryCode, di, measUnit,
                    originSaleHours, transferSaleHours, interSaleHours, status,
                    "Asia/Shanghai", 480, null, null);
        }
    }

    /** RFS 航线视图 */
    public record RfsRouteVO(
            Long id,
            String depAirportCode,
            String arrAirportCode,
            Integer transHours,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate effectiveDate,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate expireDate,
            Integer requireAttachment,
            String status) {
    }

    /** 运力概览视图 */
    public record FlightOverviewVO(
            long airportCount,
            long activeRfsRouteCount,
            long transitRuleCount,
            long todayLegCount,
            long next14DaysLegCount,
            long payloadTemplateCount) {
    }

    /** 航班动态变更 Outbox 事件体（携带结构化变更码与 UTC 时刻，供下游舱位联动） */
    public record FlightDynamicChangedEvent(
            String eventId,
            String eventType,
            Long tenantId,
            Long dynamicLegId,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            String actype,
            String flightStatus,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planDepTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planArrTimeLc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime realDepTimeLc,
            List<String> changeCodes,
            String oldActype,
            String legType,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planDepTimeUtc,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime planArrTimeUtc) {

        /** 兼容既有 14 参数构造器 */
        public FlightDynamicChangedEvent(String eventId, String eventType, Long tenantId, Long dynamicLegId,
                                         String carrierCode, String flightNo, LocalDate flightDate,
                                         String depAirportCode, String arrAirportCode, String actype,
                                         String flightStatus, LocalDateTime planDepTimeLc,
                                         LocalDateTime planArrTimeLc, LocalDateTime realDepTimeLc) {
            this(eventId, eventType, tenantId, dynamicLegId, carrierCode, flightNo, flightDate,
                    depAirportCode, arrAirportCode, actype, flightStatus,
                    planDepTimeLc, planArrTimeLc, realDepTimeLc,
                    List.of(), null, "PHYSICAL", null, null);
        }
    }
}
