package com.omni.master.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 客商字段级 Diff 审计（Append-Only）。
 *
 * @author Omni-Stack Team
 */
@Data
@TableName("md_partner_change_log")
public class MdPartnerChangeLog implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
    /** 主键 ID。 */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 租户 ID。 */
    private Long tenantId;
    /** 伙伴 ID。 */
    private Long partnerId;
    /** 变更单 ID。 */
    private Long changeRequestId;
    /** 流程实例 ID。 */
    private String processInstanceId;
    /** 变更来源：DIRECT/WORKFLOW_APPROVAL/BLACKLIST_CMD/SYNC。 */
    private String changeSource;
    /** 字段名。 */
    private String fieldName;
    /** 旧值。 */
    private String oldValue;
    /** 新值。 */
    private String newValue;
    /** 操作人用户 ID。 */
    private Long operatorUserId;
    /** 操作人名称。 */
    private String operatorName;
    /** 原因。 */
    private String reason;
    /** 操作时间。 */
    private LocalDateTime operatedTime;
}
