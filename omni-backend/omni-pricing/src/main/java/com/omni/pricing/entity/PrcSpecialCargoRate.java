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
 * 特货 N/M 倍率与最低运费实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_special_cargo_rate")
public class PrcSpecialCargoRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String splCode;
    private String splName;
    private String di;
    private String origin;
    private String dest;
    private String carrierCode;
    private BigDecimal nMultiplier;
    private BigDecimal mMultiplier;
    private BigDecimal agentMOverride;
    private BigDecimal minChargeFloor;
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
