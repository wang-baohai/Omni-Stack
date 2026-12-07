package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 内部往来配对。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_intercompany_link")
public class FinIntercompanyLink extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String sourceActionId;
    private Long fromLedgerId;
    private Long toLedgerId;
    private BigDecimal amount;
    private String currencyCode;
    private Long fromVoucherId;
    private Long toVoucherId;
    private String status;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
