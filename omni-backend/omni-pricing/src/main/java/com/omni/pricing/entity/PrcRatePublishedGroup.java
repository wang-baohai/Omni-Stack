package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 3 表发布读模型（表 1）：已发布协议组头快照实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rate_published_group")
public class PrcRatePublishedGroup extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long agreementId;
    private String agreementNo;
    private Integer versionNo;
    private String pricingMeth;
    private String salesPolicyCode;
    private String di;
    private String agentSixCode;
    private String vipCode;
    private String productCode;
    private String currencyCode;
    private String areaCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private LocalDateTime publishTime;
    private String status;

    @TableLogic
    private Integer deleted;
}
