package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 二级运价计价方式模板实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rate_template_l2")
public class PrcRateTemplateL2 extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long l1Id;
    private String templateCode;
    private String templateName;
    /** WEIGHTLEVEL / MDBL / DBSY / ZBLJ / DBLJ / DXLD / THLD / BJMS / BCMS / KCBC */
    private String pricingMeth;
    /** BULK / ULD / MIXED */
    private String packageType;
    private Integer pmFlag;
    private Integer optimalFlag;
    private Integer bookingFlag;
    private String weightLevelCode;
    private String densityLevelCode;
    private String defaultSalesPolicyCode;
    private String status;
    private String remark;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
