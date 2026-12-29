package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 运价协议基准价联动配置实体（强制要求绑定 salesPolicyCodeList）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_agreement_base_price")
public class PrcAgreementBasePrice extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long agreementId;
    private String baseAgreementNo;
    private String salesPolicyCodeList;
    private BigDecimal discountRate;
    private BigDecimal adjustAmount;

    @TableLogic
    private Integer deleted;
}
