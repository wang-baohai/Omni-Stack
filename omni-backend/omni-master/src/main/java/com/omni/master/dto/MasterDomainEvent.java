package com.omni.master.dto;

import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * 主数据领域事件统一信封（写入 Outbox 后投递至 {@code master-domain-event}）。
 *
 * @author Omni-Stack Team
 */
@Data
@Builder
public class MasterDomainEvent implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 事件 ID。 */
    private String eventId;
    /** 事件类型。 */
    private String eventType;
    /** 事件版本。 */
    private Integer eventVersion;
    /** 发生时间（yyyy-MM-dd HH:mm:ss）。 */
    private String occurredAt;
    /** 租户 ID。 */
    private Long tenantId;
    /** 生产者。 */
    private String producer;
    /** 聚合类型。 */
    private String aggregateType;
    /** 聚合 ID。 */
    private Long aggregateId;
    /** 事件载荷。 */
    private Map<String, Object> payload;
}
