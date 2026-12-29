package com.omni.booking.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * WP-06 批舱作业台、批量批复、批量改备注、航班转订与无转有分配 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingWorkbenchDtos {

    private BookingWorkbenchDtos() {
    }

    /** 批舱航班 5 块聚合看板响应 */
    public record ApproveFlightQuotaSummaryVO(
            Long flightQuotaId,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            String actype,
            String maxWeight,
            String maxVolume,
            Integer passengerNum,
            String baggageWeight,
            String baggageVolume,
            String bookedSsWeight,
            String bookedSsVolume,
            String bookedNnWeight,
            String bookedNnVolume,
            String remainingWeight,
            String remainingVolume,
            String slmCostDisplay,
            String estRevenue,
            String pullGoodsFee,
            String marginContribution,
            String cbaFlightRemark,
            boolean departed,
            boolean charterFlight) {
    }

    /** 单条批复请求项（含板箱数/优先级/组板代理/备注/限制数） */
    @Data
    public static class ApproveSegmentItem {
        @NotNull
        private Long segmentId;
        @NotBlank
        @Pattern(regexp = "^(SS|NN|UU)$")
        private String targetStatus;
        private Integer cfmPieces;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal cfmWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal cfmChargeWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal cfmVolume;
        private Integer udp;
        private Integer mdp;
        private Integer ldp;
        private Integer ldc;
        private String allocatePriorityLevel;
        private String groupAgent;
        private List<String> reqUld;
        private List<String> blnUld;
        private String accFlightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate accFlightDate;
        private String segRemarks;
        private String uldRemarks;
        private String allocateRemarks;
        private String limitFlag;
        private String remarks;
    }

    /** 批量批复请求 */
    @Data
    public static class BatchApproveRequest {
        @NotEmpty
        @Valid
        private List<ApproveSegmentItem> items;
    }

    /** 单条批复执行结果 */
    public record ApproveItemResult(
            Long segmentId,
            boolean success,
            String status,
            String skipReason) {
    }

    /** 航段备注增量编辑 12 标志位 */
    @Data
    public static class SegmentEditFlags {
        private boolean editSegRemarks;
        private boolean editUldRemarks;
        private boolean editAllocateRemarks;
        private boolean editReqUld;
        private boolean editBlnUld;
        private boolean editLimitFlag;
        private boolean editAccFlight;
        private boolean editRemarks;
        private boolean editSphcd;
        private boolean editAllocatePriorityLevel;
        private boolean editGroupAgent;
        private boolean editUldCounts;
    }

    /** 批量改备注单项（支持全部 12 标志位） */
    @Data
    public static class SegmentRemarkUpdateItem {
        @NotNull
        private Long segmentId;
        @Valid
        private SegmentEditFlags flags = new SegmentEditFlags();
        private String segRemarks;
        private String uldRemarks;
        private String allocateRemarks;
        private List<String> reqUld;
        private List<String> blnUld;
        private String limitFlag;
        private String accFlightNo;
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate accFlightDate;
        private String editSegReason;
        private String remarks;
        private String sphcd;
        private String allocatePriorityLevel;
        private String groupAgent;
        private Integer udp;
        private Integer mdp;
        private Integer ldp;
        private Integer ldc;
    }

    /** 航班转订请求 */
    @Data
    public static class FlightTransferRequest {
        @NotEmpty
        private List<@NotNull Long> segmentIds;
        @NotBlank
        private String targetCarrierCode;
        @NotBlank
        private String targetFlightNo;
        @NotNull
        @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate targetFlightDate;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String targetDepAirportCode;
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        private String targetArrAirportCode;
        private String reason;
    }

    /** 航班转订结果 */
    public record FlightTransferResult(
            int transferredCount,
            int skippedDuplicateCount,
            List<Long> detachedChildIds) {
    }

    /** 无转有预检/批量提交单项 */
    @Data
    public static class AllocateItemRequest {
        @NotBlank
        private String awbPrefix;
        @NotBlank
        private String awbNo;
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
        private String cargoDesc;
        private String sphcd;
        private String remarks;
        private List<String> attachmentUploadIds;
    }

    /** 无转有批量请求 */
    @Data
    public static class BatchAllocateRequest {
        @NotNull
        private Long parentResId;
        @NotEmpty
        @Valid
        private List<AllocateItemRequest> items;
    }

    /** 无转有行级结果 */
    public record AllocateRowResult(
            String awbPrefix,
            String awbNo,
            boolean success,
            Long childResId,
            String status,
            String errMsg) {
    }

    /** 无转有批量响应 */
    public record BatchAllocateResponse(
            Long parentResId,
            int successCount,
            int failureCount,
            List<AllocateRowResult> successAllocates,
            List<AllocateRowResult> errorAllocates) {
    }

    /** 同航线后续航班收益看板项 */
    public record FlightRevenueItemVO(
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            String bookedWeight,
            String bookingFee,
            String pullGoodsFee,
            String slmCostDisplay,
            String marginContribution) {
    }

    /** 5 面板 4 维度件重体泡重比汇总 */
    public record FourDimWeightVolVO(
            String nonUuWeight, String nonUuVolume, String nonUuRatio,
            String ssWeight, String ssVolume, String ssRatio,
            String awbNonUuWeight, String awbNonUuVolume, String awbNonUuRatio,
            String awbSsWeight, String awbSsVolume, String awbSsRatio) {
    }

    /** 5 面板 4 口径万元收入与边际贡献汇总 */
    public record FeeSummaryVO(
            String preSaleFeeWan,
            String inSaleFeeWan,
            String ssPreSaleFeeWan,
            String ssInSaleFeeWan,
            String pullGoodsFeeWan,
            String varCostWan,
            String preSaleMarginWan,
            String ssMarginWan) {
    }

    /** 5 面板增强批舱看板视图（基础汇总 + 4 维度泡重比 + 4 口径万元边贡 + 完整航程） */
    public record ApproveFivePanelVO(
            ApproveFlightQuotaSummaryVO summary,
            String voyage,
            String flightCategory,
            FourDimWeightVolVO fourDimWeightVol,
            FeeSummaryVO feeSummary) {
    }

    /** 无转有预加载单航段余量信息 */
    public record AllocateSegmentCapacityVO(
            Long segmentId,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            String status,
            String cfmWeight,
            String cfmVolume,
            String liveUsedWeight,
            String liveUsedVolume,
            String max120Weight,
            String max120Volume) {
    }

    /** 无转有预加载聚合视图（主单 + 逐段 120% 实时余量 + 已拆子票 + 算价预览） */
    public record AllocateSummaryVO(
            Long parentResId,
            String reservationNo,
            String origin,
            String dest,
            String di,
            String ownParticipantCode,
            String salesPolicyCode,
            Integer pieces,
            String weight,
            String chargeWeight,
            String volume,
            List<AllocateSegmentCapacityVO> segments,
            List<BookingCoreDtos.ReservationVO> subBookings,
            String estimatedUnitPrice,
            String estimatedTotalCharge) {
    }
}
