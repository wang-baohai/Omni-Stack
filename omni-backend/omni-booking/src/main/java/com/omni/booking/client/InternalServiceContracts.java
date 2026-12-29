package com.omni.booking.client;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 订舱服务调用 Flight / Pricing / CRM / Workflow 的本地跨服务契约 DTO。
 *
 * @author Omni-Stack Team
 */
public final class InternalServiceContracts {

    private InternalServiceContracts() {
    }

    // ==================== Flight Contracts ====================

    @Data
    public static class DynamicLegDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String carrierCode;
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String depAirportCode;
        private String arrAirportCode;
        private Integer serialNo;
        private String actype;
        private String aircraftNo;
        private String flightCategory;
        private String flightStatus;
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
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
        private Integer isSharedLeg;
        private String remark;
        private Integer version;
    }

    @Data
    public static class PayloadResolveDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long dynamicLegId;
        private String maxWeight;
        private String maxVolume;
        private Integer passengerNum;
        private String baggageWeight;
        private String baggageVolume;
        private String sourceType;
    }

    @Data
    public static class AirportDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String airportCode;
        private String airportName;
        private String cityCode;
        private String countryCode;
        private String di;
        private String measUnit;
        private Integer originSaleHours;
        private Integer transferSaleHours;
        private Integer interSaleHours;
        private String status;
    }

    @Data
    public static class RfsRouteDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String depAirportCode;
        private String arrAirportCode;
        private Integer transHours;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate effectiveDate;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate expireDate;
        private Integer requireAttachment;
        private String status;
    }

    @Data
    public static class ActiveRfsQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String depAirportCode;
        private String arrAirportCode;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime earliestDepTime;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime latestDepTime;
    }

    @Data
    public static class AirportBatchQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private List<String> airportCodes;
    }

    @Data
    public static class TransitLegItem implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String depAirportCode;
        private String arrAirportCode;
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planDepTimeLc;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime planArrTimeLc;
    }

    @Data
    public static class TransitValidateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private List<TransitLegItem> legs;
    }

    @Data
    public static class TransitValidateResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean valid;
        private String failedAirportCode;
        private Long actualMinutes;
        private Integer requiredMinutes;
        private String message;
    }

    @Data
    public static class ActypeConstraintsDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String actypeCode;
        private String iataActypeCode;
        private String bodyType;
        private String maxVolume;
        private String maxPayload;
        private String bulkMaxWeight;
        private Integer udp;
        private Integer mdp;
        private Integer ldp;
        private Integer ldc;
        private String maxDoorWidthCm;
        private String maxDoorHeightCm;
        private String maxFloorAffordability;
    }

    // ==================== Pricing Contracts ====================

    @Data
    public static class ProductValidateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String productCode;
        private String commodityCode;
        private String sphcd;
        private List<String> voyageFlights;
    }

    @Data
    public static class ProductValidateResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean valid;
        private String productCode;
        private String message;
    }

    @Data
    public static class SalesPolicyDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String salesPolicyCode;
        private String salesPolicyName;
        private String salesPolicyNameEn;
        private String policyType;
        private String applyType;
        private Integer requireLimitFlag;
        private String status;
    }

    @Data
    public static class SalesPolicyMatchQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String origin;
        private String dest;
        private String agentSixCode;
        private String vipCode;
        private String productCode;
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
    }

    @Data
    public static class SegmentShareInput implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long segmentId;
        private String depAirportCode;
        private String arrAirportCode;
        private Integer distanceWeight = 1;
    }

    @Data
    public static class RateCalcQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String origin;
        private String dest;
        private String salesPolicyCode;
        private String agentSixCode;
        private String vipCode;
        private String productCode;
        private String commodityCode;
        private String splCode;
        private String di;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String grossWeight;
        private String volume;
        private String chargeWeight;
        private String addUpWeight;
        private List<SegmentShareInput> segments;
    }

    @Data
    public static class SegmentCostInfo implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long segmentId;
        private String depAirportCode;
        private String arrAirportCode;
        private String shareRate;
        private String segmentPrice;
        private String segmentFee;
    }

    @Data
    public static class ExtraChargeItemDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String extraCode;
        private String extraName;
        private String chargeCategory;
        private String chargeUnit;
        private String quantity;
        private String unitPrice;
        private String amount;
        private String currencyCode;
        private String source;
    }

    @Data
    public static class RateCalcResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean hasValidRate;
        private String tariffCode;
        private String salesPolicyCode;
        private String weightBreakCode;
        private String billableWeight;
        private String unitPrice;
        private String totalCharge;
        private String currencyCode;
        private List<SegmentCostInfo> costSegmentInfos;
        private String message;
        // WP-P07-S02 向后兼容扩展字段（新算价引擎 v2 透传）
        private String matchedRateType;
        private String freightCharge;
        private String extraTotal;
        private List<ExtraChargeItemDTO> extraCharges;
        private String commissionAmount;
        private String exchangeRate;
        private String calcTraceId;
        private Boolean faceChargeAdjusted;
    }

    @Data
    public static class AwbValidateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String awbPrefix;
        private String awbNo;
        private String agentSixCode;
        private String iataCode;
        private String di;
    }

    @Data
    public static class AwbValidateResult implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean valid;
        private String awbPrefix;
        private String awbNo;
        private String ownerAgentSixCode;
        private String message;
    }

    @Data
    public static class AgreementQuotaCheckQuery implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String agentSixCode;
        private String salesPolicyCode;
        private String origin;
        private String dest;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String flightNo;
        private String commodityCode;
        private String splCode;
    }

    @Data
    public static class AgreementQuotaDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String agreementNo;
        private String agentSixCode;
        private String salesPolicyCode;
        private String periodType;
        private String checkType;
        private String agreedWeight;
        private String completedWeight;
        private String remainingPeriodWeight;
        private String dailyPlannedWeight;
        private String dailyActualWeight;
        private String remainingDailyWeight;
    }

    @Data
    public static class FlightCostDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String carrierCode;
        private String flightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        private String depAirportCode;
        private String actype;
        private String chargeSubtotalDisplay;
        private String varCostSubtotal;
        private String profitSubtotal;
    }

    // ==================== CRM Rating Contracts ====================

    @Data
    public static class CustomerRatingDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String agentSixCode;
        private String stationCode;
        private String di;
        private String ratingResult;
        private String ratingScore;
        private boolean matched;
    }

    // ==================== Workflow Contracts ====================

    @Data
    public static class WorkflowModelVersionDTO implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long modelId;
        private String modelKey;
        private String category;
        private Integer version;
        private String processDefinitionId;
        private String status;
    }

    @Data
    public static class WorkflowStartRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String requestId;
        private Long tenantId;
        private Long modelVersionId;
        private String businessType;
        private String businessKey;
        private Long startUserId;
        private String startUserName;
        private String title;
        private Map<String, Object> variables;
    }

    @Data
    public static class WorkflowStartResponse implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String requestId;
        private String businessType;
        private String businessKey;
        private String processInstanceId;
        private boolean replayed;
    }

    @Data
    public static class WorkflowAssignmentRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long tenantId;
        private String taskId;
        private Long userId;
        private String businessType;
        private String businessKey;
    }

    @Data
    public static class WorkflowAssignmentResponse implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private boolean valid;
        private String processInstanceId;
        private String assignmentType;
        private String message;
    }

    @Data
    public static class WorkflowCompletedEvent implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private String eventId;
        private String eventType;
        private LocalDateTime occurredAt;
        private Long tenantId;
        private String producer;
        private String businessType;
        private String businessKey;
        private String processInstanceId;
        private String result;
        private LocalDateTime completedTime;
    }
}
