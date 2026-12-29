package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 班期计划操作审计日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_schedule_log")
public class FltScheduleLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联班期 ID */
    private Long scheduleId;

    /** 班期类型 */
    private String schType;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号 */
    private String flightNo;

    /** 操作类型（CREATE/UPDATE/DELETE/TOGGLE/GENERATE） */
    private String opeType;

    /** 变更前 JSON 快照 */
    private String oldDataJson;

    /** 变更后 JSON 快照 */
    private String newDataJson;

    /** 差异摘要 */
    private String diffSummary;

    /** 操作人 */
    private String opeBy;

    /** 操作时间 */
    private LocalDateTime opeTime;
}
