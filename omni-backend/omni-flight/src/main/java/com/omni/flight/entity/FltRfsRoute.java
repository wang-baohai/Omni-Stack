package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 卡班二程自动补订航线配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_rfs_route")
public class FltRfsRoute extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 始发站三字码 */
    private String depAirportCode;

    /** 目的站三字码 */
    private String arrAirportCode;

    /** 前段到达后最小衔接小时数 */
    private Integer transHours;

    /** 生效日期 */
    private LocalDate effectiveDate;

    /** 失效日期（可空表示长期有效） */
    private LocalDate expireDate;

    /** 是否强制上传卡车附件（1 是 / 0 否） */
    private Integer requireAttachment;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
