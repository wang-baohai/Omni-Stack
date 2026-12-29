package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 杂费与服务费费率实体（支持 C/J/T/K/D 五类计费单位及上下限夹紧）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_extra_charge_rate")
public class PrcExtraChargeRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String extraCode;
    private String extraName;
    private String chargeCategory;
    private String di;
    private String origin;
    private String dest;
    private String carrierCode;
    private String splCode;
    private String chargeUnit;
    private BigDecimal unitPrice;
    private BigDecimal minWeight;
    private BigDecimal minCharge;
    private BigDecimal maxCharge;
    private String currencyCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String status;
    private String remark;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
