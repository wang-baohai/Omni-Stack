package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 区域与币种计费精度配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_area_precision")
public class PrcAreaPrecision extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 区域代码（CN / US / EU / JP / KR / GLOBAL） */
    private String areaCode;

    /** 币种代码（CNY / USD / EUR / JPY / KRW / *） */
    private String currencyCode;

    /** 计费场景（PRICE / CHARGE / EXTRA / HANDLE） */
    private String sceneType;

    /** 保留小数位数（0-6） */
    private Integer decimalScale;

    /** 舍入模式（HALF_UP / UP / DOWN / HALF_EVEN） */
    private String roundingMode;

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
