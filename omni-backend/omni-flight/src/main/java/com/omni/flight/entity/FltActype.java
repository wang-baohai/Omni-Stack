package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 机型物理约束主表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_actype")
public class FltActype extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 机型代码（如 B77F / A359） */
    private String actypeCode;

    /** 机型描述 */
    private String actypeDescription;

    /** IATA 机型代码 */
    private String iataActypeCode;

    /** 宽窄体标识（W 宽体 / N 窄体） */
    private String bodyType;

    /** 可用 ULD 类型 JSON 数组 */
    private String applyUldJson;

    /** 最大容积（m³） */
    private BigDecimal maxVolume;

    /** 最大业载（kg） */
    private BigDecimal maxPayload;

    /** 散舱最大载重（kg） */
    private BigDecimal bulkMaxWeight;

    /** 高板位数 */
    private Integer udp;

    /** 中板位数 */
    private Integer mdp;

    /** 低板位数 */
    private Integer ldp;

    /** 板箱位数 */
    private Integer ldc;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
