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
 * 协议约定考核量台账实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_agreement_quota")
public class PrcAgreementQuota extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 协议号 */
    private String agreementNo;

    /** 代理人结算六字码 */
    private String agentSixCode;

    /** 大客户码 */
    private String vipCode;

    /** 销售政策代码 */
    private String salesPolicyCode;

    /** 始发站（逗号分隔） */
    private String origin;

    /** 目的站（逗号分隔） */
    private String dest;

    /** 中转站 */
    private String transAirports;

    /** 适用航班号 */
    private String flightNo;

    /** 适用品名代码 */
    private String commodityCode;

    /** 适用特货代码 */
    private String splCode;

    /** 周期类型（WEEK / HALFMON / WHOLEMON） */
    private String periodType;

    /** 考核方式（01 周期考核 / 03 按航班日考核） */
    private String checkType;

    /** 考核日期 */
    private LocalDate checkDate;

    /** 周期约定量（kg） */
    private BigDecimal agreedWeight;

    /** 周期已完成量（kg） */
    private BigDecimal completedWeight;

    /** 日内计划量（kg，checkType=03 有效） */
    private BigDecimal dailyPlannedWeight;

    /** 日内已完成量（kg） */
    private BigDecimal dailyActualWeight;

    /** 生效日期 */
    private LocalDate effectiveDate;

    /** 失效日期 */
    private LocalDate expireDate;

    /** 状态（ACTIVE / CLOSED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
