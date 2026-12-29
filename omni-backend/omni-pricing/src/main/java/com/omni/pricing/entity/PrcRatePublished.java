package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 3 表发布读模型（表 2）：分组展开后的平铺算价索引行实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rate_published")
public class PrcRatePublished extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long publishedGroupId;
    private Long agreementId;
    private Long agreementItemId;
    private String agreementNo;
    private String pricingMeth;
    private String salesPolicyCode;
    private String di;
    private String origin;
    private String dest;
    private String transAirports;
    private String agentSixCode;
    private String vipCode;
    private String productCode;
    private String flightNo;
    private String cargoCode;
    private String splCode;
    private String uldType;
    private Integer isAllIn;
    private Integer extraFlag;
    private String allowedExtraCodes;
    private Integer optimalFlag;
    private Integer pmFlag;
    private BigDecimal minCharge;
    private String currencyCode;
    private String areaCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private LocalDateTime publishTime;
    private String status;

    @TableLogic
    private Integer deleted;
}
