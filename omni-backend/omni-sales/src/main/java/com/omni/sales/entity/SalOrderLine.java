package com.omni.sales.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/** 销售订单行。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sal_order_line")
public class SalOrderLine extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long orderId;
    private Long projectId;
    private Long quoteLineId;
    private Integer quoteVersion;
    private Integer lineNo;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discountRate;
    private BigDecimal totalAmount;
    private String taxSnapshotJson;
    private BigDecimal fulfilledQty;
    private BigDecimal returnedQty;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
