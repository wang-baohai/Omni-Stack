package com.omni.procurement.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 采购退货请求 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class PurchaseReturnRequests {

    private PurchaseReturnRequests() {
    }

    /** 创建采购退货请求。 */
    @Data
    public static class CreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        /** 请求幂等键。 */ @NotBlank @Size(max = 128) private String requestId;
        /** 来源收货行 ID。 */ @NotNull @Positive private Long receiptLineId;
        /** 退货数量。 */
        @NotNull @DecimalMin("0.000001") @Digits(integer = 13, fraction = 6)
        private BigDecimal quantity;
        /** 退货原因。 */ @NotBlank @Size(max = 500) private String reason;
        /** CREDIT（不再补发）/REPLACEMENT（供应商补发）。 */
        @Pattern(regexp = "CREDIT|REPLACEMENT")
        private String returnType = "CREDIT";
    }
}
