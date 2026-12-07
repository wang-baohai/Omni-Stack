package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 财务核准发布、可追溯至外部配置的不可变版本。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_tax_configuration")
public class FinTaxConfiguration extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String providerCode;
    private String externalConfigCode;
    private String externalVersion;
    private String legalEntityCode;
    private String currencyCode;
    private String direction;
    private String invoiceType;
    private String taxCode;
    private BigDecimal rate;
    private LocalDate effectiveFrom;
    private LocalDate effectiveThrough;
    private String approvalRef;
}
