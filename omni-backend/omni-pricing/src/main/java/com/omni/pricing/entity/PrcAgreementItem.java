package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 运价协议航线与适用条件明细实体（IS_ALL_IN 与 extraFlag 独立解耦）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_agreement_item")
public class PrcAgreementItem extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long agreementId;
    private String origin;
    private String dest;
    private Long originGroupId;
    private Long destGroupId;
    private String transAirports;
    private String flightNo;
    private String cargoCode;
    private String splCode;
    private Long cargoGroupId;
    private String uldType;
    /** 独立全包价标记（1 全包仅收 AW 制单费 / 0 非全包） */
    private Integer isAllIn;
    /** 是否收取标准杂费 */
    private Integer extraFlag;
    private String allowedExtraCodes;
    private Integer optimalFlag;
    private Integer pmFlag;
    private BigDecimal minCharge;
    private Integer sortOrder;

    @TableLogic
    private Integer deleted;
}
