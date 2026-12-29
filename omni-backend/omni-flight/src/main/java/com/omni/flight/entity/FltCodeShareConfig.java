package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 代码共享航班航段配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_code_share_config")
public class FltCodeShareConfig extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 主承运人航班号（如 MU583） */
    private String carrierFlightNo;

    /** 共享承运人航班号（如 DL7855） */
    private String shareCarrierFlightNo;

    /** 共享类型（FRONT 前段共享 / REAR 后段共享） */
    private String shareType;

    /** 出发机场三字码 */
    private String depAirportCode;

    /** 到达机场三字码 */
    private String arrAirportCode;

    /** 状态（NORMAL / DISABLED） */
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
