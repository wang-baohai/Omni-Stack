package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 单票额外费用调整实体（ADDITIONAL）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_awb_additional_fee")
public class PrcAwbAdditionalFee extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String feeNo;
    private String awbPrefix;
    private String awbNo;
    private String extraCode;
    private BigDecimal amount;
    private String currencyCode;
    private String reason;
    private String status;

    @TableLogic
    private Integer deleted;
}
