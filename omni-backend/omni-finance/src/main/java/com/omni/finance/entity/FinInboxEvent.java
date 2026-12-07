package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 财务入站事件 Inbox。 */
@Data
@TableName("fin_inbox_event")
public class FinInboxEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String consumerName;
    private String eventId;
    private String eventType;
    private String sourceKey;
    private String payloadSha256;
    private String actionSha256;
    private Long canonicalInboxId;
    private String eventPayload;
    private Long ledgerId;
    private Long voucherId;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
