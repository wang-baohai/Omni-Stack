package com.omni.master.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 主数据请求 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class MasterRequests {

    private MasterRequests() {
    }

    /** 法人分页查询。 */
    @Data
    public static class LegalEntityQuery implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 页码，从 1 开始。 */ @Min(1) private int page = 1;
        /** 每页数量。 */ @Min(1) @Max(100) private int size = 20;
        /** 编码或名称关键词。 */ @Size(max = 100) private String keyword;
        /** 状态：1 启用，0 停用。 */ @Min(0) @Max(1) private Integer status;
    }

    /** 业务范围请求。 */
    @Data
    public static class ScopeRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 范围编码。 */
        @NotBlank @Size(max = 64)
        @Pattern(regexp = "[A-Z][A-Z0-9_]{1,63}")
        private String scopeCode;
        /** 范围名称。 */ @NotBlank @Size(max = 100) private String scopeName;
    }

    /** 新建法人请求。 */
    @Data
    public static class LegalEntityCreateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 法人编码。 */
        @NotBlank @Size(max = 64)
        @Pattern(regexp = "[A-Z0-9][A-Z0-9-]{1,63}")
        private String entityCode;
        /** 法人名称。 */ @NotBlank @Size(max = 200) private String entityName;
        /** 本位币。 */ @Pattern(regexp = "[A-Z]{3}") private String baseCurrency = "CNY";
        /** 业务范围；为空时自动创建 DEFAULT。 */
        @Valid private List<ScopeRequest> scopes;
    }

    /** 修改法人请求。 */
    @Data
    public static class LegalEntityUpdateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 法人名称。 */ @NotBlank @Size(max = 200) private String entityName;
        /** 本位币。 */ @Pattern(regexp = "[A-Z]{3}") private String baseCurrency;
        /** 状态：1 启用，0 停用。 */ @NotNull @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本。 */ @NotNull @Min(0) private Integer version;
    }

    /** 组织法人映射请求。 */
    @Data
    public static class OrgMappingRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** Auth 组织单元 ID。 */ @NotNull @Positive private Long orgUnitId;
        /** 法人 ID。 */ @NotNull @Positive private Long legalEntityId;
    }

    /** SKU 分页查询。 */
    @Data
    public static class SkuQuery implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @Min(1) private int page = 1;
        @Min(1) @Max(100) private int size = 20;
        @Size(max = 100) private String keyword;
        @Min(0) @Max(1) private Integer status;
    }

    /** 单位换算请求。 */
    @Data
    public static class UnitConversionRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 32) @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}") private String fromUnit;
        @NotBlank @Size(max = 32) @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}") private String toUnit;
        @NotNull @DecimalMin(value = "0.000001") private java.math.BigDecimal factor;
    }

    /** 新建 SKU 请求。 */
    @Data
    public static class SkuCreateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9][A-Z0-9-]{1,63}") private String skuCode;
        @NotBlank @Size(max = 200) private String skuName;
        @NotBlank @Size(max = 32) @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}") private String baseUnit;
        @Size(max = 64) @Pattern(regexp = "^$|^[A-Z0-9][A-Z0-9_-]{1,63}$") private String categoryCode;
        @Valid private List<UnitConversionRequest> conversions;
    }

    /** 修改 SKU 请求。 */
    @Data
    public static class SkuUpdateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 200) private String skuName;
        @NotBlank @Size(max = 32) @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}") private String baseUnit;
        @Size(max = 64) @Pattern(regexp = "^$|^[A-Z0-9][A-Z0-9_-]{1,63}$") private String categoryCode;
        @NotNull @Min(0) @Max(1) private Integer status;
        @NotNull @Min(0) private Integer version;
    }

    /** 伙伴分页查询。 */
    @Data
    public static class PartnerQuery implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @Min(1) private int page = 1;
        @Min(1) @Max(100) private int size = 20;
        @Size(max = 100) private String keyword;
        @Pattern(regexp = "CUSTOMER|SUPPLIER") private String roleCode;
        @Min(0) @Max(1) private Integer status;
    }

    /** 新建伙伴请求。 */
    @Data
    public static class PartnerCreateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9][A-Z0-9-]{1,63}") private String partnerCode;
        @NotBlank @Size(max = 200) private String partnerName;
        @Pattern(regexp = "COMPANY|PERSON") private String partnerType = "COMPANY";
        @NotEmpty private List<@Pattern(regexp = "CUSTOMER|SUPPLIER") String> roles;
    }

    /** 修改伙伴请求。 */
    @Data
    public static class PartnerUpdateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Size(max = 200) private String partnerName;
        @Pattern(regexp = "COMPANY|PERSON") private String partnerType;
        @NotNull @Min(0) @Max(1) private Integer status;
        @NotNull @Min(0) private Integer version;
    }

    /** 伙伴角色请求。 */
    @Data
    public static class PartnerRoleRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Pattern(regexp = "CUSTOMER|SUPPLIER") private String roleCode;
    }

    /** 单条来源导入记录。 */
    @Data
    public static class SourceRecord implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank @Pattern(regexp = "PROCUREMENT|CRM|SRM") private String sourceDomain;
        @NotBlank @Pattern(regexp = "MATERIAL|CUSTOMER|SUPPLIER") private String sourceType;
        @NotBlank @Size(max = 64) private String sourceId;
        @NotBlank @Size(max = 64) private String sourceCode;
        @NotBlank @Size(max = 200) private String sourceName;
        @Size(max = 32) private String unit;
        @Pattern(regexp = "COMPANY|PERSON") private String partnerType;
        @Pattern(regexp = "CUSTOMER|SUPPLIER") private String roleCode;
    }

    /** 批量来源导入请求。 */
    @Data
    public static class SourceImportRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotEmpty @Valid private List<SourceRecord> records;
    }

    /** 复核处理请求。 */
    @Data
    public static class ReviewResolveRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotNull @Positive private Long targetId;
        @Size(max = 200) private String note;
    }
}
