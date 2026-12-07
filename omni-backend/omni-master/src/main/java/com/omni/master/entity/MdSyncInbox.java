package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 主数据事件同步幂等收件箱实体。
 *
 * @author Omni-Stack Team
 */
@Data
@TableName("md_sync_inbox")
public class MdSyncInbox implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String eventId;
    private String sourceDomain;
    private String sourceType;
    private String sourceId;
    private String status;
    private LocalDateTime createTime;
}
