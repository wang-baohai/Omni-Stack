package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 外部多源航班报文接入清洗日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_ingest_log")
public class FltIngestLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 来源系统（FOC/AOC/OTH/PLAN/SIMULATOR） */
    private String sourceSystem;

    /** 外部源航段唯一 ID */
    private String sourceSegmentId;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号 */
    private String flightNo;

    /** 航班日期 */
    private LocalDate flightDate;

    /** 出发机场三字码 */
    private String depAirportCode;

    /** 到达机场三字码 */
    private String arrAirportCode;

    /** 原始报文 SHA-256 摘要 */
    private String payloadSha256;

    /** 原始报文 JSON */
    private String rawPayloadJson;

    /** 处理状态（CREATED/UPDATED/SKIPPED_LOCK/SKIPPED_DUP/FAILED） */
    private String processStatus;

    /** 关联动态航段 ID */
    private Long dynamicLegId;

    /** 错误摘要 */
    private String errorMessage;

    /** 接收时间 */
    private LocalDateTime receivedTime;
}
