package com.omni.asset.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 固定资产实物切换命令。 */
public final class AssetOpeningDtos {

    private AssetOpeningDtos() {
    }

    /** 已核定的旧实物卡及其管理和使用归属。 */
    public record ImportCmd(
            @NotNull @Positive Long legalEntityId,
            @NotNull LocalDate openingDate,
            @NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}") String sourceSystem,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,79}") String sourceCardId,
            @NotBlank @Size(max = 80) String sourceCardNo,
            @NotBlank @Size(max = 180) String legacyRef,
            @NotBlank @Pattern(regexp = "IN_STOCK|IN_USE") String status,
            @Positive Long currentUserId,
            @Positive Long currentUnitId,
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime allocatedTime,
            @Valid @NotNull AssetRequests.CreateAssetRequest asset) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
