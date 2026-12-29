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
 * WP-08 CBA 装机计划、预配载仿真、拉货补运、代理人门户与开放平台 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingDownstreamDtos {

    private BookingDownstreamDtos() {
    }

    // ==================== CBA & 预配载仿真 ====================

    /** 预配载仿真状态视图 */
    public record PreloadingPlanStatusVO(
            String maxPayloadWeight,
            String maxPayloadVolume,
            String plannedWeight,
            String plannedVolume,
            String loadRatePct,
            String volumeRatePct,
            boolean overloadWarning,
            String uldBalanceAdvice) {
    }

    /** CBA 装机计划明细行视图 */
    public record CbaContentItemVO(
            Long resId,
            Long parentResId,
            Long segmentId,
            String origin,
            String dest,
            String awbPrefix,
            String awbNo,
            String ownParticipantCode,
            String cbaPriority,
            Integer cfmPieces,
            String cfmWeight,
            String cfmVolume,
            String cargoDesc,
            String splUld,
            String sphcd,
            String salesPolicyCode,
            String ratingResult,
            String sourceType) {
    }

    /** CBA 装机计划实时预览视图 */
    public record CbaPreviewVO(
            String cbaType,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String airportCode,
            String actype,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime deptTime,
            String flightRemark,
            Integer totalPcs,
            String totalWeight,
            String totalVol,
            Integer latestPublishCount,
            PreloadingPlanStatusVO preloadingStatus,
            List<CbaContentItemVO> items) {
    }

    /** CBA 优先级批量保存项 */
    @Data
    public static class CbaPriorityItem {
        @NotNull
        private Long segmentId;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal cbaPriority;
    }

    /** CBA 航班备注保存请求 */
    @Data
    public static class CbaFlightRemarkRequest {
        @NotBlank @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$")
        private String origin;
        private String dest;
        @Size(max = 1000)
        private String remark;
    }

    /** CBA 装机计划发布请求 */
    @Data
    public static class CbaPublishRequest {
        private String cbaType = "INT";
        @NotBlank @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$")
        private String airportCode;
        @Size(max = 1000)
        private String flightRemark;
    }

    /** CBA 发布历史主表视图 */
    public record CbaPublishVO(
            Long id,
            String cbaType,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String airportCode,
            String actype,
            String flightRemark,
            Integer totalPcs,
            String totalWeight,
            String totalVol,
            Integer publishCount,
            String loadRatePct,
            String volumeRatePct,
            boolean overloadWarning,
            String fblText,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime createTime) {
    }

    /** CBA / FBL 报文发送日志视图 */
    public record CbaMsgLogVO(
            Long id,
            Long pubId,
            String messageType,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String airportCode,
            String sendSeq,
            String fblText,
            String sendResult,
            String sendResultRemark,
            String sendBy,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime sendTime) {
    }

    // ==================== 货站拉货库存池 & 拉货补运 ====================

    /** 手工/模拟拉货库存入库运单项 */
    @Data
    public static class StockAwbInput {
        private Long resId;
        @NotBlank @Size(min = 3, max = 3)
        private String awbPrefix;
        @NotBlank @Size(min = 8, max = 8)
        private String awbNo;
        @NotBlank @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotNull @Min(1)
        private Integer stockPieces;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal stockWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal unitPrice;
    }

    /** 手工/模拟拉货库存板箱创建请求 */
    @Data
    public static class CreateCargoStockRequest {
        @NotBlank @Size(max = 64)
        private String boardNo;
        private String uldType = "BULK";
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        @NotEmpty @Valid
        private List<StockAwbInput> awbs;
    }

    /** 从 SS 订舱一键模拟拉货入库请求 */
    @Data
    public static class SimulatePullFromBookingRequest {
        @NotNull
        private Long resId;
        @NotNull
        private Long segmentId;
        private String boardNo;
        private String uldType = "BULK";
    }

    /** 库存运单明细视图 */
    public record StockAwbVO(
            Long id,
            Long stockUldId,
            Long resId,
            String awbPrefix,
            String awbNo,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            Integer stockPieces,
            String stockWeight,
            String unitPrice) {
    }

    /** 库存板箱视图 */
    public record CargoStockUldVO(
            Long id,
            String boardNo,
            String uldType,
            String depAirportCode,
            String arrAirportCode,
            String boardWeight,
            String status,
            List<StockAwbVO> awbs) {
    }

    /** 拉货补运单条分配项 */
    @Data
    public static class PullGoodsItemInput {
        @NotNull
        private Long stockAwbId;
        @NotBlank @Size(min = 2, max = 2)
        private String repCarrierCode;
        @NotBlank @Size(min = 1, max = 5)
        private String repFlightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate repFlightDate;
        @NotNull @Min(1)
        private Integer repPieces;
        @NotNull
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal repWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal fee;
    }

    /** 拉货补运保存请求（支持单运单分批或整板批量） */
    @Data
    public static class SavePullGoodsRequest {
        @NotNull
        private Long stockUldId;
        /** true 表示整板批量覆盖补运，false 表示单运单追加分批补运 */
        private boolean wholeBoardMode;
        @NotEmpty @Valid
        private List<PullGoodsItemInput> items;
    }

    /** 拉货补运明细视图 */
    public record PullGoodsItemVO(
            Long id,
            Long uldId,
            String boardNo,
            String awbPrefix,
            String awbNo,
            String origCarrierCode,
            String origFlightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate origFlightDate,
            String depAirportCode,
            String arrAirportCode,
            String repCarrierCode,
            String repFlightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate repFlightDate,
            Integer repPieces,
            String repWeight,
            String fee,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime createTime) {
    }

    // ==================== 代理人门户 & 概览 & OpenAPI ====================

    /** 代理人门户权威身份视图 */
    public record AgentPortalProfileVO(
            Long userId,
            Long tenantId,
            Long agentPartnerId,
            String agentCode,
            String accAgentCode,
            String vipCode,
            String status) {
    }

    /** 代理人门户站内通知视图 */
    public record PortalNotificationVO(
            Long id,
            String agentCode,
            String vipCode,
            Long resId,
            String action,
            String title,
            String content,
            boolean read,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime createTime) {
    }

    /** 订舱域 KPI 概览视图 */
    public record BookingOverviewVO(
            long totalReservations,
            long todayReservations,
            long ssSegments,
            long nnSegments,
            long uuSegments,
            String ssRatePct,
            long pendingChanges,
            long publishedCbaCount,
            long inStockPullCount) {
    }

    /** 开放平台订舱列表查询请求（限制日期跨度 <= 30 天） */
    @Data
    public static class OpenApiListRequest {
        private int pageNum = 1;
        private int pageSize = 20;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate startDate;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate endDate;
        private String origin;
        private String dest;
        private String ownParticipantCode;
    }

    /** 开放平台可订舱位与政策查询请求 */
    @Data
    public static class OpenApiAvailabilityRequest {
        @NotBlank @Size(min = 2, max = 2)
        private String carrierCode;
        @NotBlank @Size(min = 1, max = 5)
        private String flightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd")
        private LocalDate flightDate;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$")
        private String depAirportCode;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$")
        private String arrAirportCode;
        private String productCode;
        private String agentCode;
        private String di = "I";
    }
}
