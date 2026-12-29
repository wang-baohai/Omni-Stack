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
 * ULD 集装器基重标准实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_uld_base_weight")
public class PrcUldBaseWeight extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 板箱类型（PMC / PAG / AKE 等） */
    private String uldType;

    /** 适用机型（ALL 表示全机型） */
    private String actype;

    /** 国际/国内属性（D / I / ALL） */
    private String di;

    /** 基重（kg） */
    private BigDecimal pivotWeight;

    /** 最大限重（kg） */
    private BigDecimal maxWeight;

    /** 标准容积（m3） */
    private BigDecimal volumeCbm;

    /** 生效日期 */
    private LocalDate effectiveDate;

    /** 失效日期 */
    private LocalDate expireDate;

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
