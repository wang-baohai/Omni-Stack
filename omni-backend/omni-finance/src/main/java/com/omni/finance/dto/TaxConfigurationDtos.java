package com.omni.finance.dto;

import com.omni.common.core.finance.TaxConfigurationContracts;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/** 财务工作台录入的外部税务配置和授权引用。 */
public final class TaxConfigurationDtos {
    private TaxConfigurationDtos() {
    }

    /** 发布一版已核准的配置。 */
    public record Publish(@NotBlank @Size(max = 64) String legalEntityCode,
                          @NotBlank @Pattern(regexp = "[A-Z]{3}") String currencyCode,
                          @NotBlank @Pattern(regexp = "PURCHASE|SALE") String direction,
                          @NotBlank @Size(max = 64) String providerCode,
                          @NotBlank @Size(max = 64) String externalConfigCode,
                          @NotBlank @Size(max = 64) String externalVersion,
                          @NotBlank @Size(max = 64) String invoiceType,
                          @NotBlank @Size(max = 64) String taxCode,
                          @NotBlank @Pattern(regexp = "(?:0(?:\\.\\d{1,6})?|1(?:\\.0{1,6})?)") String rate,
                          @NotNull LocalDate effectiveFrom,
                          @NotNull LocalDate effectiveThrough,
                          @NotBlank @Size(max = 128) String approvalRef) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** Finance 中的版本明细及批准依据。 */
    public record View(TaxConfigurationContracts.Version configuration, String approvalRef)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
