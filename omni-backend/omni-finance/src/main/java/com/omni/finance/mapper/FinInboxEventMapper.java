package com.omni.finance.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinInboxEvent;
import org.apache.ibatis.annotations.Insert;

/** 财务 Inbox Mapper。 */
public interface FinInboxEventMapper extends BaseMapper<FinInboxEvent> {

    /**
     * 首次保留租户内投递 ID 和业务动作，重复命中时保留原收件。
     *
     * @param event 带显式租户的收件记录
     * @return 受影响行数
     */
    @InterceptorIgnore(tenantLine = "true")
    @Insert("""
            INSERT INTO fin_inbox_event
              (tenant_id, consumer_name, event_id, event_type, source_key, payload_sha256,
               action_sha256, canonical_inbox_id, event_payload, status)
            VALUES (#{tenantId}, #{consumerName}, #{eventId}, #{eventType}, #{sourceKey}, #{payloadSha256},
                    #{actionSha256}, #{canonicalInboxId}, #{eventPayload}, #{status})
            ON DUPLICATE KEY UPDATE id = id
            """)
    int reserve(FinInboxEvent event);
}
