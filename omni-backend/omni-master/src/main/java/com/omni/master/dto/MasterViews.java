package com.omni.master.dto;

import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 主数据视图 DTO 集合。
 *
 * @author Omni-Stack Team
 */
public final class MasterViews {

    private MasterViews() {
    }

    /** 业务范围视图。 */
    @Data
    @Builder
    public static class ScopeVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String scopeCode;
        private String scopeName;
    }

    /** 法人视图。 */
    @Data
    @Builder
    public static class LegalEntityVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String entityCode;
        private String entityName;
        private String baseCurrency;
        private Integer status;
        private Integer version;
        private LocalDateTime createTime;
        private LocalDateTime updateTime;
        private List<ScopeVO> scopes;
    }

    /** 授权范围内的法人摘要。 */
    @Data
    @Builder
    public static class AuthorizedEntityVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String entityCode;
        private String entityName;
        private String baseCurrency;
        private List<ScopeVO> scopes;
        private List<Long> orgUnitIds;
    }

    /** 内部法人摘要，供下游校验归属。 */
    @Data
    @Builder
    public static class LegalEntitySummaryVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long tenantId;
        private String entityCode;
        private String entityName;
        private String baseCurrency;
        private Integer status;
        private List<ScopeVO> scopes;
        private List<Long> orgUnitIds;
    }

    /** 按可信用户和财务范围核准的法人身份。 */
    public record FinancialEntityIdentity(Long tenantId, Long legalEntityId, String legalEntityCode)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 库存移动所用的主数据标识和本位币。缺失或停用的对象不填 ID。 */
    @Data
    @Builder
    public static class InventoryIdentityVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long tenantId;
        private Long legalEntityId;
        private String legalEntityCode;
        private String baseCurrency;
        private Long skuId;
        private String skuCode;
    }

    /** 组织映射视图。 */
    @Data
    @Builder
    public static class OrgMappingVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long orgUnitId;
        private Long legalEntityId;
    }

    /** 单位换算视图。 */
    @Data
    @Builder
    public static class UnitConversionVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String fromUnit;
        private String toUnit;
        private java.math.BigDecimal factor;
    }

    /** SKU 视图。 */
    @Data
    @Builder
    public static class SkuVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String skuCode;
        private String skuName;
        private String baseUnit;
        private String categoryCode;
        private Integer status;
        private Integer version;
        private java.util.List<UnitConversionVO> conversions;
    }

    /** 伙伴视图。 */
    @Data
    @Builder
    public static class PartnerVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String partnerCode;
        private String partnerName;
        private String partnerType;
        private Integer status;
        private Integer version;
        private java.util.List<String> roles;
    }

    /** 来源映射视图。 */
    @Data
    @Builder
    public static class SourceMappingVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String sourceDomain;
        private String sourceType;
        private String sourceId;
        private String targetType;
        private Long targetId;
        private String status;
    }

    /** 复核视图。 */
    @Data
    @Builder
    public static class MatchReviewVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String sourceDomain;
        private String sourceType;
        private String sourceId;
        private String sourceName;
        private String candidateJson;
        private String reason;
        private String status;
    }

    /** 单条导入结果。 */
    @Data
    @Builder
    public static class ImportItemVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String sourceDomain;
        private String sourceType;
        private String sourceId;
        private String action;
        private String targetType;
        private Long targetId;
    }

    /** 批量导入结果。 */
    @Data
    @Builder
    public static class ImportResultVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private int total;
        private int created;
        private int mapped;
        private int replayed;
        private int reviews;
        private java.util.List<ImportItemVO> items;
    }
}
