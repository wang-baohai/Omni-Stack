package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 运价服务事件消费幂等收件箱实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_event_inbox")
public class PrcEventInbox extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 全局唯一事件 ID */
    private String eventId;

    /** 事件类型 */
    private String eventType;

    /** 载荷 SHA-256 摘要 */
    private String payloadSha256;

    /** 处理完成时间 */
    private LocalDateTime processedTime;
}
