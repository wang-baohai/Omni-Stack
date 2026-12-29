package com.omni.booking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * WP-04 实时可用性视图、航班动态事件、规则主数据与营销域权限 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingSpaceEnhanceDtos {

    private BookingSpaceEnhanceDtos() {
    }

    /** 航班动态变更异步事件载荷（来自 omni-flight flight.dynamic.changed.v1） */
    @Data
    public static class FlightDynamicChangedEvent {
        private String eventId;
        private String eventType;
        private Long tenantId;
        private Long legId;
        private Long flightId;
        private String carrierCode;
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String depAirportCode;
        private String arrAirportCode;
        private String actype;
        private String aircraftNo;
        private String flightCategory;
        private String di;
        private String flightStatus;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planArrTimeLc;
        private String changeAction;
        private List<String> changeCodes;
    }

    /** v_routing_availability 实时视图行对象 */
    @Data
    public static class RoutingAvailabilityRow {
        private Long flightQuotaId;
        private Long dynamicLegId;
        private String carrierCode;
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String depAirportCode;
        private String arrAirportCode;
        private String actype;
        private String flightCategory;
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planArrTimeLc;
        private String flightStatus;
        private String applyType;
        private String salesPolicyCode;
        private String spSaleStatus;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime effectiveSaleStart;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime bookingDeadline;
        private BigDecimal flightTotalWeight;
        private BigDecimal flightTotalVolume;
        private BigDecimal flightReqWeight;
        private BigDecimal flightReqVolume;
        private BigDecimal flightCfmWeight;
        private BigDecimal flightCfmVolume;
        private BigDecimal flightRemainWeight;
        private BigDecimal flightRemainVolume;
        private BigDecimal spReqWeight;
        private BigDecimal spReqVolume;
        private BigDecimal spCfmWeight;
        private BigDecimal spCfmVolume;
        private BigDecimal realtimeBookedRateWeight;
        private BigDecimal realtimeBookedRateVolume;
    }

    /** v_sp_booked 政策聚合行 */
    @Data
    public static class SpBookedSummaryRow {
        private String carrierCode;
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String depAirportCode;
        private String arrAirportCode;
        private String salesPolicyCode;
        private BigDecimal spReqWeight;
        private BigDecimal spReqVolume;
        private BigDecimal spCfmWeight;
        private BigDecimal spCfmVolume;
    }

    /** 实时航线余量分页视图（数值格式化为十进制字符串） */
    public record RoutingAvailabilityVO(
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
            String applyType,
            String salesPolicyCode,
            String spSaleStatus,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime effectiveSaleStart,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime bookingDeadline,
            String flightTotalWeight,
            String flightTotalVolume,
            String flightReqWeight,
            String flightCfmWeight,
            String flightRemainWeight,
            String flightRemainVolume,
            String spReqWeight,
            String spCfmWeight,
            String realtimeBookedRateWeight,
            String realtimeBookedRateVolume) {
    }

    /** 有效可售航班查询请求 */
    @Data
    public static class ActiveFlightQuery {
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
        private String depAirportCode;
        private String arrAirportCode;
        private String carrierCode;
        private String flightNo;
        private String di;
    }

    /** 机型板箱保存请求 */
    @Data
    public static class ActypeUldSaveRequest {
        @NotBlank private String actype;
        @NotBlank private String uldType;
        @NotBlank private String uldCategory = "MDP";
        private Integer isReqAllowed = 1;
        private Integer isBlnAllowed = 1;
        private Integer displayOrder = 10;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 航线管辖保存请求 */
    @Data
    public static class AirRouteControlSaveRequest {
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String depAirportCode;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String arrAirportCode;
        @NotBlank private String controlCityCode;
        @NotBlank @Pattern(regexp = "^[DI]$") private String di = "D";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate expireDate;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 包舱公司保存请求 */
    @Data
    public static class CharterCompanySaveRequest {
        @NotBlank private String companyCode;
        @NotBlank private String companyName;
        private String contactName;
        private String contactPhone;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 包舱公司人员绑定请求 */
    @Data
    public static class CharterCompanyUserBindRequest {
        @NotNull private Long companyId;
        @NotNull private Long userId;
        private String username;
    }

    /** 航站禁运保存请求 */
    @Data
    public static class EmbargoAirportSaveRequest {
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String embargoAirportCode;
        private String applySplGroupCode;
        private String applySplCode;
        private String applyCommodityCode;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate expireDate;
        @NotBlank private String embargoMessage;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 特货分组保存请求 */
    @Data
    public static class SplGroupSaveRequest {
        @NotBlank private String groupCode;
        @NotBlank private String groupName;
        @NotBlank private String splCodes;
        private Integer sort = 10;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** BUP 协议授权保存请求 */
    @Data
    public static class LicenseAgreementSaveRequest {
        @NotBlank private String participantCode;
        @NotBlank private String agreementCode;
        @NotBlank private String carrierCode;
        private String depAirportCode;
        private String arrAirportCode;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate expireDate;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 国家计量单位保存请求 */
    @Data
    public static class CfgUnitSaveRequest {
        @NotBlank private String countryCode;
        @NotBlank private String measUnit = "CM";
        @NotBlank private String volUnit = "MC";
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate effectiveDate;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 外航预置保存请求 */
    @Data
    public static class PreForeignFlightSaveRequest {
        @NotBlank private String carrierCode;
        @NotBlank private String flightNo = "***";
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String origin;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String dest;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate expireDate;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 营销大区保存请求 */
    @Data
    public static class MarketingDeptSaveRequest {
        @NotBlank private String deptCode;
        @NotBlank private String deptName;
        private String regionType = "DOMESTIC";
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 营销营业点保存请求 */
    @Data
    public static class MarketingOfficeSaveRequest {
        @NotNull private Long deptId;
        @NotBlank private String officeCode;
        @NotBlank private String officeName;
        @NotBlank private String cityCode;
        private String adminCities;
        @Pattern(regexp = "^[ADI]$") private String di = "A";
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 营销域数据权限保存请求 */
    @Data
    public static class DataPermissionSaveRequest {
        @NotBlank private String permissionName;
        @NotBlank @Pattern(regexp = "^(ALL|DEPT|OFFICE|CUSTOMIZED)$") private String scopeType = "OFFICE";
        @Pattern(regexp = "^[ADI]$") private String applyDi = "A";
        private String customizedDepts;
        private String customizedOffices;
        private String customizedCities;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 用户营销归属绑定请求 */
    @Data
    public static class UserSettingSaveRequest {
        @NotNull private Long userId;
        private String username;
        private Long marketingOfficeId;
        private Long dataPermissionId;
        private String domainCode = "IMI";
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }

    /** 代理人-VIP 大客户授权保存请求 */
    @Data
    public static class ParticipantVipSaveRequest {
        @NotBlank private String agentCode;
        @NotBlank private String vipCode;
        private String vipName;
        @Pattern(regexp = "^[ADI]$") private String di = "A";
        private String cityCode;
        @Pattern(regexp = "^(ENABLED|DISABLED)$") private String status = "ENABLED";
    }
}
