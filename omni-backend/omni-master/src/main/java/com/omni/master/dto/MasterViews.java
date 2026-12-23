package com.omni.master.dto;

import com.omni.common.core.partner.EnterpriseProfile;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 主数据视DTO 集合。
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

    /** 库存移动所用的主数据标识和本位币。缺失或停用的对象不ID。 */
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
        private String creditCode;
        private String domicileType;
        private String shortName;
        private String mnemonicCode;
        private String approvalStatus;
        private String businessStatus;
        private Integer blacklisted;
        private Integer isInternal;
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
        private int updated;
        private int replayed;
        private int reviews;
        private java.util.List<ImportItemVO> items;
    }

    /** 客商×我方法人绑定视图。 */
    @Data
    @Builder
    public static class PartnerLegalEntityVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private Long legalEntityId;
        private String legalEntityCode;
        private String roleCode;
        private String cooperationStatus;
        private String settlementMode;
        private String paymentTermCode;
        private String defaultCurrency;
        private String keyAccountCode;
        private String financeAccountCode;
        private Long ownerUserId;
        private Long ownerUnitId;
        private String creditPoolMode;
        private Integer version;
    }

    /** 客商地址视图。 */
    @Data
    @Builder
    public static class PartnerAddressVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private String addressType;
        private String countryCode;
        private String province;
        private String city;
        private String district;
        private String detailAddress;
        private String postalCode;
        private Integer defaultFlag;
        private Integer status;
        private Integer version;
    }

    /** 客商税务开票档案视图。 */
    @Data
    @Builder
    public static class PartnerTaxProfileVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private String taxNo;
        private String invoiceTitle;
        private String taxpayerType;
        private String registeredAddress;
        private String registeredPhone;
        private String bankName;
        private String bankAccountNo;
        private String invoiceEmail;
        private Integer defaultFlag;
        private Integer status;
        private Integer version;
    }

    /** 客商银行账户视图。 */
    @Data
    @Builder
    public static class PartnerBankAccountVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private String accountUsage;
        private String currencyCode;
        private String accountName;
        private String accountNo;
        private String bankName;
        private String bankBranch;
        private String bankCode;
        private String swiftCode;
        private Integer primaryFlag;
        private Integer status;
        private Integer version;
    }

    /** 客商资质证照视图。 */
    @Data
    @Builder
    public static class PartnerQualificationVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private String qualificationType;
        private String qualificationName;
        private String qualificationNo;
        private String issuingAuthority;
        private LocalDate issueDate;
        private LocalDate expiryDate;
        private Integer status;
        private Integer version;
    }

    /** 客商外部系统编码视图。 */
    @Data
    @Builder
    public static class PartnerExtCodeVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private Long legalEntityId;
        private String extSystem;
        private String extCode;
        private Integer status;
        private Integer version;
    }

    /** 客商集团/关联群组视图。 */
    @Data
    @Builder
    public static class PartnerGroupVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String groupCode;
        private String groupName;
        private String groupType;
        private Long parentPartnerId;
        private Integer status;
        private Integer version;
        private java.util.List<PartnerGroupMemberVO> members;
    }

    /** 客商群组成员视图。 */
    @Data
    @Builder
    public static class PartnerGroupMemberVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long groupId;
        private Long partnerId;
        private String groupType;
    }

    /** 客商内部法人绑定视图（供下游下单/开票准入校验）。 */
    @Data
    @Builder
    public static class PartnerLegalEntityBindingVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long partnerId;
        private String partnerCode;
        private String partnerName;
        private Integer partnerStatus;
        private String approvalStatus;
        private String businessStatus;
        private Integer blacklisted;
        private Integer isInternal;
        private Long legalEntityId;
        private String legalEntityCode;
        private String roleCode;
        private boolean bound;
        private String cooperationStatus;
        private String settlementMode;
        private String paymentTermCode;
        private String creditPoolMode;
        private Long creditGroupId;
        private String financeAccountCode;
        private PartnerTaxProfileVO defaultTaxProfile;
        private PartnerBankAccountVO defaultBankAccount;
    }

    /** 客商 360 汇总视图。 */
    @Data
    @Builder
    public static class PartnerOverviewVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private PartnerVO partner;
        private java.util.List<PartnerLegalEntityVO> legalEntityBindings;
        private PartnerTaxProfileVO defaultTaxProfile;
        private PartnerBankAccountVO defaultBankAccount;
        private PartnerAddressVO registeredAddress;
        private Long creditGroupId;
    }

    /** 客商治理策略视图。 */
    @Data
    @Builder
    public static class PartnerPolicyVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String businessSegment;
        private String roleCode;
        private String partnerCategory;
        private String approvalMode;
        private String workflowCategory;
        private java.util.List<String> requiredBeforeSubmit;
        private java.util.List<String> reapprovalTriggerFields;
        private Integer exemptInternalPartner;
        private Integer creditControlEnabled;
        private Integer status;
        private Integer version;
    }

    /** 客商变更单视图。 */
    @Data
    @Builder
    public static class PartnerChangeRequestVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long partnerId;
        private String requestNo;
        private String changeType;
        private String status;
        private String beforeSnapshotJson;
        private String afterSnapshotJson;
        private String diffJson;
        private String financeSupplementJson;
        private Integer approvalAttempt;
        private String workflowRequestId;
        private String workflowBusinessKey;
        private Long workflowModelVersionId;
        private String processInstanceId;
        private String workflowStartStatus;
        private String submittedBy;
        private String submittedTime;
        private String completedTime;
        private String rejectReason;
        private Integer version;
    }

    /** 客商字段级变更日志视图。 */
    @Data
    @Builder
    public static class PartnerChangeLogVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String fieldName;
        private String oldValue;
        private String newValue;
        private String operatedTime;
        private String operatorName;
    }

    /** 客商变更提交结果视图。 */
    @Data
    @Builder
    public static class PartnerChangeSubmitVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 处理结果：APPLIED_DIRECT / APPROVAL_SUBMITTED。 */
        private String action;
        /** 变更字段列表。 */
        private java.util.List<String> changedFields;
        /** 生成的变更单（走审批时非空）。 */
        private PartnerChangeRequestVO changeRequest;
    }

    /** 建档预判重命中项。 */
    @Data
    @Builder
    public static class PartnerPreflightHitVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 命中类型：CREDIT_CODE/NAME/SHORT_NAME。 */
        private String hitType;
        private Long partnerId;
        private String partnerCode;
        private String maskedName;
        private String maskedCreditCode;
        /** 冲突级别：BLOCK/WARN。 */
        private String conflictLevel;
        private String reason;
        /** 已有来源映射摘要（domain:type:sourceId）。 */
        private java.util.List<String> sourceMappings;
    }

    /** 建档预判重结果。 */
    @Data
    @Builder
    public static class PartnerPreflightResultVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 总体冲突级别：BLOCK/WARN/NONE。 */
        private String conflictLevel;
        /** 是否允许提交建档。 */
        private boolean allowSubmit;
        private java.util.List<PartnerPreflightHitVO> hits;
        private java.util.List<EnterpriseProfile> suggestions;
        private EnterpriseProfile verifiedProfile;
    }
}
