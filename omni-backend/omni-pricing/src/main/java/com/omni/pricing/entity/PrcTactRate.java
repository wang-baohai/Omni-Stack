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
 * TACT 公布运价实体（含国际 period 期次、手工 agmId 优先级与本/外航区分）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_tact_rate")
public class PrcTactRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long agmId;
    private String sourceType;
    private String period;
    private String di;
    private String origin;
    private String dest;
    private String carrierCode;
    private String cargoCode;
    private String parentCargoCode;
    private String rateClass;
    private BigDecimal weightBreak;
    private BigDecimal unitPrice;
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
