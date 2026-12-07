package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 供应商账单与未清应付 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class InvoiceDtos {

    private InvoiceDtos() {
    }

    /** 创建供应商账单。 */
    @Data
    public static class CreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 请求幂等键。 */ @NotBlank @Size(max = 128) private String requestId;
        /** 采购订单 ID。 */ @NotNull @Positive private Long poId;
        /** 供应商发票号。 */ @NotBlank @Size(max = 64) private String invoiceNo;
        /** 发票日期。 */ @NotNull private LocalDate invoiceDate;
        /** 摘要。 */ @Size(max = 500) private String memo;
        /** 账单行。 */ @NotEmpty @Size(max = 200) private List<@NotNull @Valid Line> lines;
    }

    /** 供应商账单行。 */
    @Data
    public static class Line implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 采购订单行 ID。 */ @NotNull @Positive private Long poLineId;
        /** 数量。 */
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal quantity;
        /** 单价。 */
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal unitPrice;
    }

    /** 经复核的未入账差异更正。原采购单、供应商、票号和日期由已有账单确定。 */
    @Data
    public static class RematchRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 每次更正的幂等键。 */ @NotBlank @Size(max = 128) private String requestId;
        /** 客户端读取的账单版本。 */ @NotNull @Min(0) private Integer version;
        /** 财务核对依据或已批准原单更正的引用。 */ @NotBlank @Size(max = 128) private String approvalRef;
        /** 更正原因。 */ @NotBlank @Size(max = 500) private String reason;
        /** 更正后的完整未税账单行。 */ @NotEmpty @Size(max = 200) private List<@NotNull @Valid Line> lines;
    }

    /** 账单查询。 */
    @Data
    public static class Query implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer page = 1;
        private Integer size = 10;
        @Size(max = 16) private String status;
        @Positive private Long poId;
    }

    /** 账单视图。 */
    @Data
    public static class InvoiceView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String invoiceNo;
        private Long poId;
        private Long supplierId;
        private String currencyCode;
        private String invoiceDate;
        private String status;
        private String totalAmount;
        private Long voucherId;
        private Integer version;
        private Integer matchRevisionNo;
        private String memo;
        private List<InvoiceLineView> lines;
    }

    /** 账单明细视图。 */
    @Data
    public static class InvoiceLineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer lineNo;
        private Long poLineId;
        private Long projectId;
        private String materialCode;
        private String unit;
        private String quantity;
        private String unitPrice;
        private String totalAmount;
        private String matchedQty;
        private String status;
    }

    /** 差异视图。 */
    @Data
    public static class ExceptionView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long invoiceId;
        private String status;
        private String reason;
        private String detail;
        private String createTime;
    }

    /** 未清应付视图。 */
    @Data
    public static class ApView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long invoiceId;
        private Long supplierId;
        private String currencyCode;
        private String originalAmount;
        private String paidAmount;
        private String creditedAmount;
        private String outstandingAmount;
        private String status;
    }
}
