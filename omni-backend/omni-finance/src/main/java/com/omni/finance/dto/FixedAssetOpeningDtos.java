package com.omni.finance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/** 固定资产期初的输入及可复核回执。 */
public final class FixedAssetOpeningDtos {

    private static final String AMOUNT = "[0-9]{1,16}(\\.[0-9]{1,2})?";

    private FixedAssetOpeningDtos() {
    }

    /** 附在已过账总账期初批次下的完整固定资产清单。 */
    public record ImportCmd(@NotBlank @Size(max = 128) String batchKey,
                            @NotNull @Size(min = 1, max = 100) List<@Valid @NotNull Line> assets)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 既有直线折旧资产的旧账事实和剩余寿命。 */
    public record Line(@NotNull @Positive Long assetId,
                       @NotBlank @Pattern(regexp = AMOUNT) String originalCost,
                       @NotBlank @Pattern(regexp = AMOUNT) String accumulatedDepreciation,
                       @NotBlank @Pattern(regexp = AMOUNT) String accumulatedImpairment,
                       @NotBlank @Pattern(regexp = AMOUNT) String residualValue,
                       @NotBlank @Pattern(regexp = AMOUNT) String netValue,
                       @NotNull @Min(1) @Max(600) Integer usefulLifeMonths,
                       @NotNull @Min(0) @Max(600) Integer remainingMonths,
                       @NotNull LocalDate legacyCapitalizedDate,
                       @NotNull LocalDate depreciationStartDate,
                       @NotBlank @Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])") String legacyThroughPeriod,
                       @NotBlank @Size(max = 64) String depreciationPolicyRef,
                       @NotBlank @Size(max = 180) String legacyDepreciationRef) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 同一总账批次的固定资产控制额和导入状态。 */
    public record Receipt(String status, String batchKey, Long openingVoucherId, String ledgerCode,
                          String legalEntityCode, String currencyCode, LocalDate openingDate,
                          String originalCost, String accumulatedDepreciation, String netValue,
                          List<AssetReceipt> assets) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 财务期初冻结的原卡引用、期初金额、剩余折旧及录入依据。 */
    public record AssetReceipt(Long fixedAssetId, Long assetId, String assetNo, String sourceSystem,
                               String sourceCardId, String sourceCardNo, String cardReference,
                               String originalCost, String accumulatedDepreciation, String netValue,
                               String residualValue, int usefulLifeMonths, int remainingMonths,
                               LocalDate legacyCapitalizedDate, LocalDate depreciationStartDate, String legacyThroughPeriod,
                               String firstDepreciationPeriod, String depreciationPolicyRef,
                               String legacyDepreciationRef) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
