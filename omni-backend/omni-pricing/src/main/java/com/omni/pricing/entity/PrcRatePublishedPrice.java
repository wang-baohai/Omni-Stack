package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 3 表发布读模型（表 3）：按 weightBreak 升序 + breakCode 升序排列的发布态价格明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rate_published_price")
public class PrcRatePublishedPrice extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long publishedId;
    private Long agreementId;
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
