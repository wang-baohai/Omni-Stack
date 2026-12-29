package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * IATA 时刻报文收发审计日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_scr_log")
public class FltScrLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 航季编码 */
    private String seasonCode;

    /** 申请机场三字码 */
    private String applyAirport;

    /** 动作（SEND / RECEIVE） */
    private String action;

    /** 来源（FLIGHT_TIME_APPLY / IMPORT_APPLY / MANUAL_RECEIVE） */
    private String actionFrom;

    /** 关键摘要信息 */
    private String keyInfo;

    /** 完整 SSIM/SCR 报文原文 */
    private String paperInfo;
}
