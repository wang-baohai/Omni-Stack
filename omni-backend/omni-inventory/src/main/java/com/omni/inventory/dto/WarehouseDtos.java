package com.omni.inventory.dto;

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
 * 仓库与库位参照数据治理 DTO。
 *
 * @author Omni-Stack Team
 */
public final class WarehouseDtos {

    private WarehouseDtos() {
    }

    /** 仓库视图。 */
    @Data
    @Builder
    public static class WarehouseView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String warehouseCode;
        private String warehouseName;
        private String legalEntityCode;
        private Integer status;
        private Integer version;
    }

    /** 库位视图。 */
    @Data
    @Builder
    public static class LocationView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long warehouseId;
        private String locationCode;
        private String locationName;
        private Integer status;
        private Integer version;
    }

    /** 新建仓库请求。 */
    @Data
    public static class CreateWarehouseRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{1,63}") private String warehouseCode;
        @NotBlank @Size(max = 200) private String warehouseName;
        @NotBlank @Size(max = 64) private String legalEntityCode;
    }

    /** 更新仓库请求。 */
    @Data
    public static class UpdateWarehouseRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 200) private String warehouseName;
        @NotNull @Min(0) @Max(1) private Integer status;
        @NotNull @Min(0) private Integer version;
    }

    /** 新建库位请求。 */
    @Data
    public static class CreateLocationRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{1,63}") private String locationCode;
        @NotBlank @Size(max = 200) private String locationName;
    }
}
