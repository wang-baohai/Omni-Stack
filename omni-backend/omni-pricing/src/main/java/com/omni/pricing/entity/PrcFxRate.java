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
 * 运价币种汇率实体（支持 30 天窗口直兑、逆兑与 CNY 桥接）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_fx_rate")
public class PrcFxRate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 源币种代码 */
    private String fromCurrency;

    /** 目标币种代码 */
    private String toCurrency;

    /** 汇率生效日期 */
    private LocalDate rateDate;

    /** 6 位精度汇率值 */
    private BigDecimal exchangeRate;

    /** 来源类型（MANUAL / SYNC） */
    private String sourceType;

    /** 状态（ACTIVE / DISABLED） */
    private String status;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
