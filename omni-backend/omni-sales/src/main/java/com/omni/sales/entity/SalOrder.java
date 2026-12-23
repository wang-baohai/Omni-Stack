package com.omni.sales.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 销售订单。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_order")
public class SalOrder extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String legalEntityCode;
    private Long quoteId;
    private Long opportunityId;
    private String openingSourceKey;
    private LocalDate openingDate;
    private Long partnerId;
    private String orderNo;
    private String status;
    private String currencyCode;
    private BigDecimal totalAmount;
    private String confirmRequestId;
    /** 是否已纳入信控冻结（对账巡检识别口径）。 */
    private Integer creditFrozen;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
