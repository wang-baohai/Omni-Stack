package com.omni.sales.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 销售报价行。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_quote_line")
public class SalQuoteLine extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long quoteId;
    private Integer lineNo;
    private Long skuId;
    private Long projectId;
    private String skuCode;
    private String skuName;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discountRate;
    private BigDecimal totalAmount;
    private String taxSnapshotJson;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
