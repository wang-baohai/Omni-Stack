package com.omni.finance.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 会计科目参照数据治理 DTO。
 *
 * @author Omni-Stack Team
 */
public final class AccountDtos {

    private AccountDtos() {
    }

    /** 会计科目视图。 */
    @Data
    @Builder
    public static class AccountView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long ledgerId;
        private String accountCode;
        private String accountName;
        private String accountType;
        private Integer status;
        private Integer version;
    }

    /** 新建会计科目请求。 */
    @Data
    public static class CreateAccountRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long ledgerId;
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9][A-Z0-9._-]{1,63}") private String accountCode;
        @NotBlank @Size(max = 200) private String accountName;
        @NotBlank @Pattern(regexp = "ASSET|LIABILITY|EQUITY|REVENUE|EXPENSE") private String accountType;
    }

    /** 切换会计科目状态请求。 */
    @Data
    public static class UpdateStatusRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotNull @Min(0) @Max(1) private Integer status;
        @NotNull @Min(0) private Integer version;
    }
}
