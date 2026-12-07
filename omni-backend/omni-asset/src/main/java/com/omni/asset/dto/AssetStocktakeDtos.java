package com.omni.asset.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 资产盘点 DTO。
 *
 * @author Omni-Stack Team
 */
public final class AssetStocktakeDtos {

    private AssetStocktakeDtos() {
    }

    /** 创建盘点记录。 */
    @Data
    public static class CreateRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotNull @Positive private Long assetId;
        @NotNull private Boolean actualFound;
        @Size(max = 500) private String note;
    }

    /** 确认盘点。 */
    @Data
    public static class ConfirmRequest implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 128) private String actionId;
    }

    /** 盘点视图。 */
    @Data
    public static class StocktakeView implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
        private Long id;
        private String stocktakeNo;
        private Long assetId;
        private String expectedStatus;
        private Boolean actualFound;
        private String approvalStatus;
        private String status;
        private String confirmedActionId;
        private Long writeOffVoucherId;
        private String note;
    }
}
