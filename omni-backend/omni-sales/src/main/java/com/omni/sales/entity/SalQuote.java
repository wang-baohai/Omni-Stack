package com.omni.sales.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 销售报价。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_quote")
public class SalQuote extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String legalEntityCode;
    private Long opportunityId;
    private Integer opportunityVersion;
    private Long customerId;
    private Long partnerId;
    private String quoteNo;
    private String status;
    private String currencyCode;
    private BigDecimal totalAmount;
    private String requestId;
    private String memo;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
