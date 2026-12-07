package com.omni.finance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 外部票据过账的会计规则发布接口。 */
public final class TaxPostingRuleDtos {
    private TaxPostingRuleDtos() {
    }

    /** 已批准的账簿科目映射。未配置的方向维持停用。 */
    public record Publish(@NotNull @Positive Integer versionNo, @NotNull LocalDate effectiveFrom,
                          @NotBlank @Size(max = 64) String providerCode,
                          @Size(max = 32) String inputAccountCode, @Size(max = 32) String outputAccountCode,
                          @NotBlank @Size(max = 128) String approvalRef) {
    }

    /** 财务规则与发布时绑定的科目及批准引用。 */
    public record View(String ruleVersion, Integer versionNo, LocalDate effectiveFrom,
                       String providerCode, String inputAccountCode, String outputAccountCode, String approvalRef) {
    }
}
