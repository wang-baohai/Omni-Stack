package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 运价业务流水号生成器配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_serial_config")
public class PrcSerialConfig extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 业务类型（AGREEMENT / TEMPLATE / ADJUST / QUOTA_RELIEF / PENALTY） */
    private String bizType;

    /** 流水号前缀 */
    private String prefix;

    /** 日期格式（如 yyyyMMdd） */
    private String datePattern;

    /** 流水位宽 */
    private Integer seqLength;

    /** 当前日期键 */
    private String currentDateKey;

    /** 当前已分配最大序号 */
    private Long currentSeq;

    /** 状态（ACTIVE / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
