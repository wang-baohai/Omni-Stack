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
import java.time.LocalDate;
import java.util.List;

/**
 * 主数据请DTO 集合。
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
        /** 状态：1 启用 停用。 */ @Min(0) @Max(1) private Integer status;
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
        /** 状态：1 启用 停用。 */ @NotNull @Min(0) @Max(1) private Integer status;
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
        /** 统一社会信用代码/税号。 */ @Size(max = 64) private String creditCode;
        /** 客商简称。 */ @Size(max = 100) private String shortName;
        /** 助记码。 */ @Size(max = 64) private String mnemonicCode;
        /** 境内外类型：DOMESTIC/OVERSEAS。 */ @Pattern(regexp = "DOMESTIC|OVERSEAS") private String domicileType;
        /** 客商分类：DIRECT/AGENT/INTERNAL/INDIVIDUAL。 */ @Pattern(regexp = "DIRECT|AGENT|INTERNAL|INDIVIDUAL") private String partnerCategory;
        /** 业务板块。 */ @Size(max = 64) private String businessSegment;
        /** 是否按草稿建档（等待准入审批）。 */ private Boolean asDraft;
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
        /** 统一社会信用代码/税号（事件载荷的 taxNo）。 */ @Size(max = 64) private String taxNo;
        /** 上游生命周期状态。 */ @Size(max = 32) private String status;
        /** 上游是否已删除：1 是，0 否。 */ private Integer deleted;
        /** 上游正交黑名单标记：1 是，0 否。 */ private Integer blacklisted;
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

    /** 客商×我方法人×角色绑定请求。 */
    @Data
    public static class PartnerLegalEntityBindRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 我方法人编码。 */ @NotBlank @Size(max = 64) private String legalEntityCode;
        /** 角色：CUSTOMER/SUPPLIER。 */ @NotBlank @Pattern(regexp = "CUSTOMER|SUPPLIER") private String roleCode;
        /** 结算模式：PREPAID/CREDIT。 */ @Pattern(regexp = "PREPAID|CREDIT") private String settlementMode;
        /** 付款条件编码。 */ @Size(max = 64) private String paymentTermCode;
        /** 默认币种。 */ @Size(max = 3) private String defaultCurrency;
        /** 关键客户核算码。 */ @Size(max = 64) private String keyAccountCode;
        /** 财务往来核算码。 */ @Size(max = 64) private String financeAccountCode;
        /** 专属销采购归口用户 ID。 */ private Long ownerUserId;
        /** 专属销采购归口组织 ID。 */ private Long ownerUnitId;
        /** 信控资金池共享模式。 */ @Pattern(regexp = "ENTITY_SINGLE|ENTITY_SHARED|GROUP_SHARED") private String creditPoolMode;
    }

    /** 客商×我方法人绑定更新请求。 */
    @Data
    public static class PartnerLegalEntityUpdateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 乐观锁版本。 */ @NotNull @Min(0) private Integer version;
        /** 合作状态：ACTIVE/SUSPENDED/TERMINATED。 */ @Pattern(regexp = "ACTIVE|SUSPENDED|TERMINATED") private String cooperationStatus;
        /** 结算模式：PREPAID/CREDIT。 */ @Pattern(regexp = "PREPAID|CREDIT") private String settlementMode;
        /** 付款条件编码。 */ @Size(max = 64) private String paymentTermCode;
        /** 默认币种。 */ @Size(max = 3) private String defaultCurrency;
        /** 关键客户核算码。 */ @Size(max = 64) private String keyAccountCode;
        /** 财务往来核算码。 */ @Size(max = 64) private String financeAccountCode;
        /** 专属销采购归口用户 ID。 */ private Long ownerUserId;
        /** 专属销采购归口组织 ID。 */ private Long ownerUnitId;
        /** 信控资金池共享模式。 */ @Pattern(regexp = "ENTITY_SINGLE|ENTITY_SHARED|GROUP_SHARED") private String creditPoolMode;
    }

    /** 客商地址请求（新更新共用，更新时 version 必填）。 */
    @Data
    public static class PartnerAddressRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 地址用途：REGISTERED/BILLING/SHIPPING/MAILING。 */ @NotBlank @Pattern(regexp = "REGISTERED|BILLING|SHIPPING|MAILING") private String addressType;
        /** 国家/地区代码。 */ @Size(max = 8) private String countryCode;
        /** 省。 */ @Size(max = 100) private String province;
        /** 市。 */ @Size(max = 100) private String city;
        /** 区县。 */ @Size(max = 100) private String district;
        /** 详细地址。 */ @NotBlank @Size(max = 500) private String detailAddress;
        /** 邮编。 */ @Size(max = 16) private String postalCode;
        /** 是否默认地址。 */ @Min(0) @Max(1) private Integer defaultFlag;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新时必填）。 */ @Min(0) private Integer version;
    }

    /** 客商税务开票档案请求。 */
    @Data
    public static class PartnerTaxProfileRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 纳税人识别号。 */ @Size(max = 64) private String taxNo;
        /** 发票抬头。 */ @NotBlank @Size(max = 200) private String invoiceTitle;
        /** 纳税人类型。 */ @Pattern(regexp = "GENERAL|SMALL_SCALE|OVERSEAS") private String taxpayerType;
        /** 注册地址。 */ @Size(max = 500) private String registeredAddress;
        /** 注册电话。 */ @Size(max = 64) private String registeredPhone;
        /** 开户行名称。 */ @Size(max = 200) private String bankName;
        /** 开户行账号。 */ @Size(max = 128) private String bankAccountNo;
        /** 发票接收邮箱。 */ @Size(max = 200) private String invoiceEmail;
        /** 是否默认开票档案。 */ @Min(0) @Max(1) private Integer defaultFlag;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新时必填）。 */ @Min(0) private Integer version;
    }

    /** 客商银行账户请求。 */
    @Data
    public static class PartnerBankAccountRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 账户用途。 */ @Pattern(regexp = "RECEIPT|PAYMENT|BOTH") private String accountUsage;
        /** 币种。 */ @Size(max = 3) private String currencyCode;
        /** 账户名称。 */ @NotBlank @Size(max = 200) private String accountName;
        /** 银行账号。 */ @NotBlank @Size(max = 128) private String accountNo;
        /** 开户行名称。 */ @NotBlank @Size(max = 200) private String bankName;
        /** 开户行支行。 */ @Size(max = 200) private String bankBranch;
        /** 银行编码。 */ @Size(max = 64) private String bankCode;
        /** SWIFT 编码。 */ @Size(max = 32) private String swiftCode;
        /** 是否默认账户。 */ @Min(0) @Max(1) private Integer primaryFlag;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新时必填）。 */ @Min(0) private Integer version;
    }

    /** 客商资质证照请求。 */
    @Data
    public static class PartnerQualificationRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 资质类型。 */ @NotBlank @Size(max = 64) private String qualificationType;
        /** 资质名称。 */ @NotBlank @Size(max = 200) private String qualificationName;
        /** 资质编号。 */ @Size(max = 128) private String qualificationNo;
        /** 发证机关。 */ @Size(max = 200) private String issuingAuthority;
        /** 发证日期。 */ private LocalDate issueDate;
        /** 到期日期。 */ private LocalDate expiryDate;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新时必填）。 */ @Min(0) private Integer version;
    }

    /** 客商外部系统编码请求。 */
    @Data
    public static class PartnerExtCodeRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 法人 ID 表示全局。 */ @Min(0) private Long legalEntityId;
        /** 外部系统。 */ @NotBlank @Pattern(regexp = "SAP|ORACLE_EBS|TAX_CTRL|CRM_LEGACY|FINANCE") private String extSystem;
        /** 外部编码。 */ @NotBlank @Size(max = 128) private String extCode;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新时必填）。 */ @Min(0) private Integer version;
    }

    /** 客商集团/关联群组请求。 */
    @Data
    public static class PartnerGroupRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 群组编码（新建必填）。 */ @Size(max = 64) private String groupCode;
        /** 群组名称。 */ @NotBlank @Size(max = 200) private String groupName;
        /** 群组类型。 */ @Pattern(regexp = "CORPORATE_GROUP|CREDIT_SHARING|AFFILIATED") private String groupType;
        /** 上级伙伴 ID。 */ private Long parentPartnerId;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新时必填）。 */ @Min(0) private Integer version;
    }

    /** 客商群组成员请求。 */
    @Data
    public static class PartnerGroupMemberRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 成员伙伴 ID。 */ @NotNull @Positive private Long partnerId;
    }

    /** 客商集团群组查询。 */
    @Data
    public static class PartnerGroupQuery implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 页码，从 1 开始。 */ @Min(1) private int page = 1;
        /** 每页数量。 */ @Min(1) @Max(100) private int size = 20;
        /** 编码或名称关键词。 */ @Size(max = 100) private String keyword;
        /** 群组类型。 */ @Pattern(regexp = "CORPORATE_GROUP|CREDIT_SHARING|AFFILIATED") private String groupType;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
    }

    /** 客商×我方法人绑定启停请求。 */
    @Data
    public static class PartnerLegalEntityStatusRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 乐观锁版本。 */ @NotNull @Min(0) private Integer version;
        /** 目标合作状态。 */ @NotBlank @Pattern(regexp = "ACTIVE|SUSPENDED|TERMINATED") private String cooperationStatus;
    }

    /** 内部批量伙伴摘要请求（最100 个）。 */
    @Data
    public static class PartnerBatchSummaryRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 伙伴 ID 列表。 */ @NotEmpty @Size(max = 100) private List<@NotNull @Positive Long> partnerIds;
    }

    /** 客商治理策略请求。 */
    @Data
    public static class PartnerPolicyRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 业务板块。 */ @Size(max = 64) private String businessSegment;
        /** 角色。 */ @Pattern(regexp = "CUSTOMER|SUPPLIER|ALL") private String roleCode;
        /** 客商分类。 */ @Pattern(regexp = "DIRECT|AGENT|INTERNAL|INDIVIDUAL|ALL") private String partnerCategory;
        /** 审批模式。 */ @Pattern(regexp = "EXEMPT|SINGLE_STAGE|TWO_STAGE") private String approvalMode;
        /** 流程分类。 */ @Size(max = 64) private String workflowCategory;
        /** 提交前资料清单。 */ private List<@Size(max = 64) String> requiredBeforeSubmit;
        /** 触发重审字段清单。 */ private List<@Size(max = 64) String> reapprovalTriggerFields;
        /** 内部客商是否免审。 */ @Min(0) @Max(1) private Integer exemptInternalPartner;
        /** 是否启用信控。 */ @Min(0) @Max(1) private Integer creditControlEnabled;
        /** 状态。 */ @Min(0) @Max(1) private Integer status;
        /** 乐观锁版本（更新必填）。 */ @Min(0) private Integer version;
    }

    /** 客商变更提交请求。 */
    @Data
    public static class PartnerChangeSubmitRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 变更类型。 */ @NotBlank @Pattern(regexp = "ONBOARDING|PROFILE_UPDATE|RENAME|FINANCE_SUPPLEMENT") private String changeType;
        /** 角色（缺ALL）。 */ @Pattern(regexp = "CUSTOMER|SUPPLIER|ALL") private String roleCode;
        /** 业务板块（缺DEFAULT）。 */ @Size(max = 64) private String businessSegment;
        /** 客商分类（缺省取伙伴当前分类）。 */ @Pattern(regexp = "DIRECT|AGENT|INTERNAL|INDIVIDUAL|ALL") private String partnerCategory;
        /** 伙伴名称（敏感字段）。 */ @Size(max = 200) private String partnerName;
        /** 简称。 */ @Size(max = 100) private String shortName;
        /** 统一社会信用代码（敏感字段）。 */ @Size(max = 64) private String creditCode;
        /** 开票税号（敏感字段）。 */ @Size(max = 64) private String taxNo;
        /** 开票银行账号（敏感字段）。 */ @Size(max = 128) private String bankAccountNo;
        /** 财务核算码。 */ @Size(max = 64) private String financeAccountCode;
        /** 付款条件编码。 */ @Size(max = 64) private String paymentTermCode;
        /** 目标我方法人编码。 */ @Size(max = 64) private String legalEntityCode;
        /** 外部系统编码系统。 */ @Pattern(regexp = "SAP|KINGDEE|YONYOU|WMS|TMS|ERP_LEGACY|OTHER") private String extSystem;
        /** 外部系统编码。 */ @Size(max = 128) private String extCode;
        /** 客户端幂等请求 ID。 */ @Size(max = 128) private String clientRequestId;
        /** 提交原因。 */ @Size(max = 500) private String reason;
    }

    /** 财务审补录请求。 */
    @Data
    public static class PartnerFinanceSupplementRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 目标我方法人编码。 */ @Size(max = 64) private String legalEntityCode;
        /** 角色。 */ @Pattern(regexp = "CUSTOMER|SUPPLIER") private String roleCode;
        /** 财务核算码。 */ @Size(max = 64) private String financeAccountCode;
        /** 付款条件编码。 */ @Size(max = 64) private String paymentTermCode;
        /** 客商分类。 */ @Pattern(regexp = "DIRECT|AGENT|INTERNAL|INDIVIDUAL") private String partnerCategory;
        /** 乐观锁版本（可选）。 */ @Min(0) private Integer version;
    }

    /** 客商黑名单命令请求。 */
    @Data
    public static class PartnerBlacklistRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 乐观锁版本。 */ @NotNull @Min(0) private Integer version;
        /** 拉黑原因。 */ @NotBlank @Size(max = 500) private String reason;
    }

    /** 通用版本命令请求。 */
    @Data
    public static class VersionRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 乐观锁版本。 */ @NotNull @Min(0) private Integer version;
    }

    /** 建档预判重请求。 */
    @Data
    public static class PartnerPreflightRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        /** 企业名称。 */ @Size(max = 200) private String name;
        /** 统一社会信用代码。 */ @Size(max = 64) private String creditCode;
        /** 简称。 */ @Size(max = 100) private String shortName;
    }
}
