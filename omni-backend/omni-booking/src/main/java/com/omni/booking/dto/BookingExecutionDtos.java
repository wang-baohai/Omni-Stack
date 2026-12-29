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
 * WP-06 超限大件货物、包车调度、CBA 双粒度备注/操作台账与拉货分组 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class BookingExecutionDtos {

    private BookingExecutionDtos() {
    }

    // ==================== 超限货物 ====================

    /** 按运单初始化超限货物视图（含 omni-flight 舱门约束校验结果） */
    public record ExceedGoodsInitVO(
            String awbPrefix,
            String awbNo,
            Long resId,
            String origin,
            String transfer1,
            String transfer2,
            String transfer3,
            String dest,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String actype,
            String dimsDesc,
            String maxDoorWidthCm,
            String maxDoorHeightCm,
            String maxFloorAffordability) {
    }

    /** 超限货物保存请求 */
    @Data
    public static class ExceedGoodsSaveRequest {
        @NotBlank @Size(min = 3, max = 3) private String awbPrefix;
        @NotBlank @Size(min = 8, max = 8) private String awbNo;
        private Long resId;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String origin;
        private String transfer1;
        private String transfer2;
        private String transfer3;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String dest;
        @NotBlank @Size(min = 2, max = 2) private String carrierCode;
        @NotBlank private String flightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate flightDate;
        private String actype;
        private String dimsDesc;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal singleMaxWeight;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal lengthCm;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal widthCm;
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        private BigDecimal heightCm;
        private Integer ifOpen = 0;
        @Pattern(regexp = "^(UNDO|DONE)$") private String status = "UNDO";
        private String remark;
        private List<String> attachmentUploadIds;
    }

    /** 超限货物视图 */
    public record ExceedGoodsVO(
            Long id,
            String awbPrefix,
            String awbNo,
            Long resId,
            String origin,
            String transfer1,
            String transfer2,
            String transfer3,
            String dest,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String actype,
            String dimsDesc,
            String singleMaxWeight,
            String lengthCm,
            String widthCm,
            String heightCm,
            boolean doorCheckPassed,
            String doorCheckMessage,
            boolean ifOpen,
            String status,
            String remark,
            List<BookingCoreDtos.AttachmentVO> attachments) {
    }

    // ==================== 包车调度 ====================

    /** 包车车型数量明细项 */
    @Data
    public static class TruckDetailItem {
        @NotBlank private String truckType;
        @NotNull @Min(1) private Integer truckNum;
    }

    /** 包车关联运单项 */
    @Data
    public static class TruckWaybillItem {
        @NotBlank @Size(min = 3, max = 3) private String awbPrefix;
        @NotBlank @Size(min = 8, max = 8) private String awbNo;
        private Long resId;
    }

    /** 包车调度保存请求 */
    @Data
    public static class TruckSaveRequest {
        private String truckNo;
        @NotBlank @Size(min = 2, max = 2) private String carrierCode;
        @NotBlank private String flightNo;
        @NotNull @JsonFormat(pattern = "yyyy-MM-dd") private LocalDate flightDate;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String depAirportCode;
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") private String arrAirportCode;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") private LocalDateTime dispatchTime;
        @Pattern(regexp = "^(SCHEDULED|DISPATCHED|COMPLETED|CANCELLED)$") private String status = "SCHEDULED";
        private String remark;
        @NotEmpty @Valid private List<TruckDetailItem> details;
        @Valid private List<TruckWaybillItem> waybills;
    }

    /** 包车调度聚合视图 */
    public record TruckVO(
            Long id,
            String truckNo,
            String carrierCode,
            String flightNo,
            @JsonFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            String depAirportCode,
            String arrAirportCode,
            Integer truckTotal,
            @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime dispatchTime,
            String status,
            String remark,
            List<TruckDetailItem> details,
            List<TruckWaybillItem> waybills) {
    }

    // ==================== 拉货按 ULD 分组（BULK 置底） ====================

    /** 拉货按板箱分组补运查询视图（BULK 排最末） */
    public record PullGoodsUldGroupVO(
            Long uldId,
            String boardNo,
            String uldType,
            String depAirportCode,
            String arrAirportCode,
            boolean bulk,
            List<BookingDownstreamDtos.PullGoodsItemVO> items) {
    }
}
