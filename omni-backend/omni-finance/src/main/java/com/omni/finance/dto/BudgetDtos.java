package com.omni.finance.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 预算 DTO。
 *
 * @author Omni-Stack Team
 */
public final class BudgetDtos {

    private BudgetDtos() {
    }

    /** 预算创建命令。 */
    @Data
    public static class BudgetCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @Size(max = 64) private String ledgerCode;
        @NotBlank @Size(max = 7) private String periodCode;
        @NotBlank @Size(max = 64) private String budgetCode;
        @NotBlank @Size(max = 200) private String budgetName;
        @NotNull @DecimalMin("0.00") private BigDecimal amount;
    }

    /** 预算承诺命令。 */
    @Data
    public static class CommitCmd implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @Size(max = 64) private String ledgerCode;
        @NotBlank @Size(max = 64) private String budgetCode;
        @NotBlank @Size(max = 7) private String periodCode;
        @NotBlank @Size(max = 128) private String sourceActionId;
        @NotNull @DecimalMin("0.01") private BigDecimal amount;
    }

    /** 预算视图。 */
    @Data
    public static class BudgetView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String ledgerCode;
        private String periodCode;
        private String budgetCode;
        private String budgetName;
        private String amount;
        private String occupiedAmount;
        private String availableAmount;
        private String actualAmount;
    }

    /** 预算承诺视图。 */
    @Data
    public static class CommitmentView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String sourceActionId;
        private String budgetCode;
        private String amount;
        private String status;
    }
}
