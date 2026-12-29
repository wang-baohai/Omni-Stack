package com.omni.booking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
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
 * WP-05 订舱主聚合根 CRUD、二程卡班补订、RFS 附件与板箱调拨 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingCoreDtos {

    private BookingCoreDtos() {
    }

    /** 订舱航段输入项 */
    @Data
    public static class SegmentInput {
        private Long id;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @NotBlank
        @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank
        @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime std;
        private String actype;
        private String voyageType = "S";
        private String bookingClass = "A";
        /** 更新时可传 DEL 逻辑删除未确认航段 */
        private String actionFlag;
        @NotNull
        @Min(1)
        private Integer reqPieces;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal reqWeight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal reqChargeWeight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal reqVolume;
        private Integer udp;
        private Integer mdp;
        private Integer ldp;
        private Integer ldc;
        private List<String> reqUld;
        private List<String> blnUld;
        private String salesPolicyCode;
        private String segRemarks;
        private String uldRemarks;
        private String allocateRemarks;
    }

    /** 订舱创建/修改请求 */
    @Data
    public static class BookingSaveRequest {
        private Long id;
        private String awbPrefix;
        private String awbNo;
        private String bookedFrom = "WEB";
        private Long agentPartnerId;
        @NotBlank
        private String ownParticipantCode;
        private String accAgentCode;
        private String vipParticipantCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String origin;
        private String transfer1;
        private String transfer2;
        private String transfer3;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String dest;
        private String di;
        @NotNull
        @Min(1)
        private Integer pieces;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal weight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal chargeWeight;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal volume;
        private String dimsDesc;
        private String measUnit = "CM";
        private String density;
        private String commodityCode;
        @NotBlank
        @Size(max = 1000)
        private String cargoDesc;
        private String sphcd;
        private String uldFlag = "N";
        private String productCode;
        private String salesPolicyCode;
        private String limitFlag;
        private String remarks;
        private List<String> attachmentUploadIds;
        @NotEmpty
        @Valid
        private List<SegmentInput> segments;
    }

    /** 订舱航段视图 */
    public record SegmentVO(
            Long id,
            Long resId,
            Long parentResId,
            Long parentSegmentId,
            String depAirportCode,
            String arrAirportCode,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime std,
            String actype,
            String voyageType,
            String status,
            Integer reqPieces,
            String reqWeight,
            String reqChargeWeight,
            String reqVolume,
            Integer cfmPieces,
            String cfmWeight,
            String cfmChargeWeight,
            String cfmVolume,
            Integer arrPieces,
            String arrWeight,
            String arrChargeWeight,
            String arrVolume,
            String reqUldJson,
            String blnUldJson,
            String accFlightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate accFlightDate,
            String salesPolicyCode,
            String autoConfirm,
            Long ruleConfirmedId,
            String estPullWeight,
            String estPullFee,
            String price,
            String fee,
            String shareRate,
            String ratingResult,
            String ratingScore,
            String segRemarks,
            String uldRemarks,
            String allocateRemarks,
            String editSegReason,
            Integer version) {
    }

    /** 订舱聚合根详情视图 */
    public record ReservationVO(
            Long id,
            String reservationNo,
            String awbPrefix,
            String awbNo,
            String awbType,
            Long parentResId,
            String bookedFrom,
            String ownParticipantCode,
            String accAgentCode,
            String vipParticipantCode,
            String origin,
            String transfer1,
            String transfer2,
            String transfer3,
            String dest,
            String di,
            Integer pieces,
            String weight,
            String chargeWeight,
            String volume,
            String dimsDesc,
            String measUnit,
            String commodityCode,
            String cargoDesc,
            String sphcd,
            String uldFlag,
            String productCode,
            String salesPolicyCode,
            String limitFlag,
            String ratePrice,
            String fee,
            String remarks,
            Long ownerUserId,
            Long ownerUnitId,
            Integer version,
            List<SegmentVO> segments,
            List<AttachmentVO> attachments) {
    }

    /** 附件视图 */
    public record AttachmentVO(
            Long id,
            Long resId,
            String recSubType,
            String uploadId,
            String fileName,
            String contentType,
            Long fileSize) {
    }

    /** RFS 附件预检结果 */
    public record RfsAttachmentPreCheckVO(
            boolean required,
            boolean satisfied,
            int rfsSegmentCount,
            int boundAttachmentCount,
            String message) {
    }

    /** 修改预估拉货重量请求 */
    @Data
    public static class EstPullWeightRequest {
        @NotNull
        private Long segmentId;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal estPullWeight;
    }

    /** 订舱领域 Outbox 事件体 */
    @Data
    public static class BookingDomainEvent {
        private String eventId;
        private String eventType;
        private Long tenantId;
        private Long resId;
        private String reservationNo;
        private String awbPrefix;
        private String awbNo;
        private String ownParticipantCode;
        private String accAgentCode;
        private String vipParticipantCode;
        private String origin;
        private String dest;
        private String di;
        private String salesPolicyCode;
        private String productCode;
        private String commodityCode;
        private String sphcd;
        private LocalDate flightDate;
        private String flightNo;
        private BigDecimal deltaWeight;
        private String action;
    }
}
