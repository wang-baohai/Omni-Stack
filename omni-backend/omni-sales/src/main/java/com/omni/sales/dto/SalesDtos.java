package com.omni.sales.dto;

import com.omni.common.core.finance.TaxConfigurationContracts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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
 * 销售报价与订单 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class SalesDtos {

    private SalesDtos() {
    }

    /** 创建报价草稿。 */
    @Data
    public static class CreateQuoteRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 请求幂等键。 */ @NotBlank @Size(max = 128) private String requestId;
        /** CRM 商机 ID。 */ @NotNull @Positive private Long opportunityId;
        /** 法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 币种。 */ @NotBlank @Size(max = 3) private String currencyCode;
        /** 摘要。 */ @Size(max = 500) private String memo;
        /** 报价行。 */ @NotEmpty @Size(max = 200) private List<@Valid Line> lines;
    }

    /** 报价/订单行输入。 */
    @Data
    public static class Line implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** SKU ID。 */ @NotNull @Positive private Long skuId;
        /** 项目 ID，普通行留空。 */ @Positive private Long projectId;
        /** 本次报价明确选择的外部税务配置版本。 */ @Positive private Long taxConfigurationId;
        /** 数量。 */
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal quantity;
        /** 单价。 */
        @NotNull @DecimalMin("0") @Digits(integer = 13, fraction = 6)
        private BigDecimal unitPrice;
        /** 折扣率 0-1。 */
        @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 6)
        private BigDecimal discountRate;
    }

    /** 确认报价生成订单。 */
    @Data
    public static class ConfirmRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 确认动作幂等键。 */ @NotBlank @Size(max = 128) private String confirmRequestId;
    }

    /** 查询。 */
    @Data
    public static class Query implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer page = 1;
        private Integer size = 10;
        @Size(max = 16) private String status;
    }

    /** 报价视图。 */
    @Data
    public static class QuoteView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String quoteNo;
        private Long opportunityId;
        private Integer opportunityVersion;
        private Long customerId;
        private Long partnerId;
        private String status;
        private String currencyCode;
        private String totalAmount;
        private String memo;
        private List<LineView> lines;
    }

    /** 订单视图。 */
    @Data
    public static class OrderView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String orderNo;
        private Long quoteId;
        private Long opportunityId;
        private String openingSourceKey;
        private LocalDate openingDate;
        private Long partnerId;
        private String status;
        private String currencyCode;
        private String totalAmount;
        private String legalEntityCode;
        private List<OrderLineView> lines;
    }

    /** 行视图。 */
    @Data
    public static class LineView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Integer lineNo;
        private Long skuId;
        private Long projectId;
        private String skuCode;
        private String skuName;
        private String unit;
        private String quantity;
        private String unitPrice;
        private String discountRate;
        private String totalAmount;
        private TaxConfigurationContracts.Snapshot taxSnapshot;
    }

    /** 订单行视图。 */
    @Data
    public static class OrderLineView extends LineView {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private Long quoteLineId;
        private Integer quoteVersion;
        private String fulfilledQty;
        private String returnedQty;
    }
}
