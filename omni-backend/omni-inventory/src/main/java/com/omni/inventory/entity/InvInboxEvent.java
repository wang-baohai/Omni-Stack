package com.omni.inventory.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 库存事件收件箱。 */
@Data
@TableName("inv_inbox_event")
public class InvInboxEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String consumerName;
    private String eventId;
    private String eventType;
    private String sourceActionId;
    private String payloadSha256;
    private String status;
    private String errorMessage;
    private String receiptPayload;
    private LocalDateTime nextRetryAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
