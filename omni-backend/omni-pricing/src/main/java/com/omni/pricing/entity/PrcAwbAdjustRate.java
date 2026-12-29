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
 * 账前/账后运单级调整实体（ZQ/ZH/SPAZQ/SPAZH）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_awb_adjust_rate")
public class PrcAwbAdjustRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String adjustNo;
    private String adjustType;
    private String awbPrefix;
    private String awbNo;
    private String di;
    private String origin;
    private String dest;
    private String flightNo;
    private LocalDate flightDate;
    private String agentSixCode;
    private Integer isAllIn;
    private BigDecimal bulkyRate;
    private BigDecimal adjustedUnitPrice;
    private BigDecimal adjustedCharge;
    private String currencyCode;
    private String reason;
    private String status;
    private String remark;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
