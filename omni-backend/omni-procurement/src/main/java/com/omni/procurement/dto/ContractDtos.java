package com.omni.procurement.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 采购合同 DTO。
 *
 * @author Omni-Stack Team
 */
public final class ContractDtos {

    private ContractDtos() {
    }

    /** 合同创建请求。 */
    @Data
    public static class CreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) private String contractNo;
        @NotBlank @Size(max = 200) private String contractName;
        @NotNull @Positive private Long supplierId;
        @NotBlank @Size(max = 64) private String legalEntityCode;
        @NotBlank @Pattern(regexp = "[A-Z]{3}") private String currencyCode;
        @NotNull @DecimalMin("0.01") private BigDecimal totalLimit;
        @NotNull private LocalDate validFrom;
        @NotNull private LocalDate validTo;
        @Size(max = 1000) private String terms;
    }

    /** 合同视图。 */
    @Data
    public static class ContractView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String contractNo;
        private String contractName;
        private Long supplierId;
        private String legalEntityCode;
        private String currencyCode;
        private String totalLimit;
        private String consumedAmount;
        private String remainingAmount;
        private String validFrom;
        private String validTo;
        private String terms;
        private String status;
    }

    /** 合同列表。 */
    @Data
    public static class ContractList implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private List<ContractView> records;
        private long total;
    }

    /** 供应商履约摘要。 */
    @Data
    public static class PerformanceView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long supplierId;
        private long purchaseOrderCount;
        private String orderedAmount;
        private String receivedQuantity;
        private String rejectedQuantity;
        private String returnedQuantity;
        private long onTimeReceipts;
        private long lateReceipts;
        private String fromDate;
        private String toDate;
    }
}
