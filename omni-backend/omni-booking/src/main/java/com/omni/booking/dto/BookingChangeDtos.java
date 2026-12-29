package com.omni.booking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * WP-07 订舱变更审批申请与差异明细 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingChangeDtos {

    private BookingChangeDtos() {
    }

    public static final String TYPE_FLIGHT_UU = "FLIGHT_UU";
    public static final String TYPE_FLIGHT_EDIT = "FLIGHT_EDIT";
    public static final String TYPE_FLIGHT_TRANSFER = "FLIGHT_TRANSFER";
    public static final String TYPE_SALES_POLICY = "SALES_POLICY";

    /** 提交订舱变更申请统一请求 */
    @Data
    public static class SubmitChangeRequest {
        @NotNull
        private Long resId;
        private List<Long> segmentIds;
        @NotBlank
        @Pattern(regexp = "^(FLIGHT_UU|FLIGHT_EDIT|FLIGHT_TRANSFER|SALES_POLICY)$")
        private String changeType;
        private String changeSource = "WEB";
        @Size(max = 1000)
        private String changeReason;

        // FLIGHT_EDIT 直连生效字段（数量与密度）
        private Integer newPieces;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal newWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal newChargeWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal newVolume;
        private String newDensity;

        // FLIGHT_EDIT 走审批字段（备注与特货）
        private String newRemarks;
        private String newSphcd;
        private String newSegRemarks;
        private String newUldRemarks;

        // FLIGHT_TRANSFER 目标航班字段
        private String targetCarrierCode;
        private String targetFlightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate targetFlightDate;
        private String targetDepAirportCode;
        private String targetArrAirportCode;

        // SALES_POLICY 变更字段（支持统一政策变更或异构多航段政策明细列表）
        private String newSalesPolicyCode;
        private List<String> newBlnUld;
        private String newLimitFlag;
        private List<SegmentSalesPolicyChangeItem> segmentSalesPolicyItems;
    }

    /** 异构多航段销售政策变更明细项 */
    @Data
    public static class SegmentSalesPolicyChangeItem {
        @NotNull
        private Long segmentId;
        private String salesPolicyCode;
        private List<String> reqUld;
        private List<String> blnUld;
    }

    /** 变更差异明细视图 */
    public record ChangeDetailVO(
            Long id,
            Long segmentId,
            String fieldName,
            String oldValue,
            String newValue) {
    }

    /** 变更申请单视图 */
    public record ChangeRequestVO(
            Long id,
            String changeNo,
            Long resId,
            Long segmentId,
            String ownParticipantCode,
            String changeType,
            String changeSource,
            String changeReason,
            String changeReply,
            String status,
            Integer approvalAttempt,
            String workflowStartStatus,
            String processInstanceId,
            Integer executeSuccess,
            String executeRemark,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime createTime,
            List<ChangeDetailVO> details) {
    }

    /** 变更提交响应（支持 FLIGHT_EDIT 混合拆分为直连 AGREED 单 + 审批单） */
    public record SubmitChangeResponse(
            ChangeRequestVO directAgreedChange,
            ChangeRequestVO approvalChange,
            String message) {
    }
}
