package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 机型货舱约束实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_actype_cabin")
public class FltActypeCabin extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联机型主表 ID */
    private Long actypeId;

    /** 机型代码 */
    private String actypeCode;

    /** 货舱类型（MAIN_DECK / LOWER_FWD / LOWER_AFT / BULK） */
    private String cabinType;

    /** 可用 ULD 类型 JSON 数组 */
    private String applyUldJson;

    /** ULD 位数 */
    private Integer uldNumber;

    /** 最大容积（m³） */
    private BigDecimal maxVolume;

    /** 最大业载（kg） */
    private BigDecimal maxPayload;

    /** 地板承受力（kg/m²） */
    private Integer floorAffordability;

    /** 装载限制说明 */
    private String loadLimit;

    /** 温控条件说明 */
    private String temperatureCondition;

    /** 备注 */
    private String remark;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
