package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 运价协议明细价格矩阵实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_agreement_item_price")
public class PrcAgreementItemPrice extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long agreementId;
    private Long itemId;
    private String breakCode;
    private BigDecimal weightBreak;
    private String densityCode;
    private String uldType;
    private String priceType;
    private BigDecimal unitPrice;
    private Integer sortOrder;

    @TableLogic
    private Integer deleted;
}
