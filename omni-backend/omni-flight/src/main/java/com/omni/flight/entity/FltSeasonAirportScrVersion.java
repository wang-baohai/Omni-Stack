package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 境外航站 SCR 确认版本快照头表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_airport_scr_version")
public class FltSeasonAirportScrVersion extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 航季编码 */
    private String flightSession;

    /** SCR 类型 */
    private String scrType;

    /** 版本号（{season}{scrType}{MMddHHmm}） */
    private String versionNo;

    /** 快照记录条数 */
    private Integer recordCount;

    /** 备注 */
    private String remark;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
