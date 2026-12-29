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
 * 货运阶梯运价表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_rate_tariff")
public class PrcRateTariff extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 运价编码 */
    private String tariffCode;

    /** 销售政策代码 */
    private String salesPolicyCode;

    /** 始发站三字码 */
    private String origin;

    /** 目的站三字码 */
    private String dest;

    /** 结算六字码（空表示公开价） */
    private String agentSixCode;

    /** 大客户码（空表示不限） */
    private String vipCode;

    /** 产品代码（空表示不限） */
    private String productCode;

    /** 品名代码 */
    private String commodityCode;

    /** 特货代码 */
    private String splCode;

    /** 国内 D / 国际 I */
    private String di;

    /** 重量分界点（M / N / Q45 / Q100 / Q300 / Q500 / Q1000） */
    private String weightBreakCode;

    /** 区间最小重量（kg） */
    private BigDecimal minWeight;

    /** 区间最大重量（kg，空表示无上限） */
    private BigDecimal maxWeight;

    /** 单价（每 kg） */
    private BigDecimal unitPrice;

    /** 最低收费 */
    private BigDecimal minCharge;

    /** 币种代码 */
    private String currencyCode;

    /** 生效日期 */
    private LocalDate effectiveDate;

    /** 失效日期 */
    private LocalDate expireDate;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
