package com.omni.common.service.erp;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** 采购、销售分别使用的未结订单切换清单与回执。 */
public final class OrderOpeningDtos {

    private OrderOpeningDtos() {
    }

    /** 同一服务、法人、币种和切换日下的已冻结订单清单。 */
    public record Batch(
            @NotBlank @Size(max = 128) String batchKey,
            @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_.-]{0,31}") String sourceSystem,
            @NotBlank @Size(max = 64) String legalEntityCode,
            @NotBlank @Pattern(regexp = "[A-Z]{3}") String currencyCode,
            @NotNull LocalDate cutoverDate,
            @NotBlank @Size(max = 128) String approvalRef,
            @NotNull @Positive Integer expectedOrderCount,
            @NotNull @Positive Integer expectedOpenLineCount,
            @NotNull @DecimalMin("0") @Digits(integer = 17, fraction = 4) BigDecimal expectedNetAmount,
            @NotEmpty @Size(max = 30) List<@NotNull @Valid Order> orders) {
    }

    /** 原始订单与当前已映射伙伴。采购附带新账收货资料及责任用户。 */
    public record Order(
            @NotBlank @Size(max = 64) String sourceOrderId,
            @NotBlank @Size(max = 64) String sourceOrderNo,
            @NotNull LocalDate orderDate,
            @NotNull @Positive Long partnerId,
            @Valid Delivery delivery,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid Line> lines) {
    }

    /** 采购收货使用的现有订单交付字段。 */
    public record Delivery(
            @NotBlank @Size(max = 200) String title, @Positive Long ownerUserId,
            LocalDate expectedDate, @NotBlank @Size(max = 500) String address,
            @NotBlank @Size(max = 100) String contactName, @NotBlank @Size(max = 50) String contactPhone) {
    }

    /** 旧账原行及其切换余额。物料和项目使用下一账套的主键。 */
    public record Line(
            @NotBlank @Size(max = 64) String sourceLineId,
            @NotNull @Positive Integer lineNo, @NotNull @Positive Long itemId,
            @NotBlank @Size(max = 32) String unit,
            @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6) BigDecimal orderedQty,
            @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 6) BigDecimal fulfilledQty,
            @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 6) BigDecimal waivedQty,
            @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 6) BigDecimal openQty,
            @Size(max = 128) String legacyRef,
            @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 6) BigDecimal unitPrice,
            @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 6)
            BigDecimal discountRate,
            @Positive Long projectId, @Positive Long taxConfigurationId) {

        /** 计算切换后订单金额，沿用各服务的未税金额精度。 */
        public BigDecimal netAmount(int scale) {
            return openQty.multiply(unitPrice).multiply(BigDecimal.ONE.subtract(discountRate))
                    .setScale(scale, RoundingMode.HALF_UP);
        }
    }

    /** 同批的固定回执，查询后续履约量使用现有订单接口。 */
    public record Receipt(
            Long id, String status, String batchKey, String sourceSystem, String legalEntityCode, String currencyCode,
            LocalDate cutoverDate, String approvalRef, int orderCount, int openLineCount, String netAmount,
            List<ImportedOrder> orders) {
    }

    /** 提供给切换核对的已落地批次和控制总额。 */
    public record CutoverReceipt(Long id, String batchKey, String legalEntityCode, String currencyCode,
                                 LocalDate cutoverDate, String approvalRef, int orderCount, int openLineCount,
                                 String netAmount) {
    }

    /** 原单与当前订单的映射。 */
    public record ImportedOrder(Long orderId, String orderNo, String sourceOrderId, String sourceOrderNo,
                                LocalDate orderDate, Long partnerId, List<ImportedLine> lines) {
    }

    /** 原行、切换额度及现有订单行引用。无剩余的原行仅在回执保留。 */
    public record ImportedLine(Long orderLineId, Line source, String netAmount) {
    }
}
