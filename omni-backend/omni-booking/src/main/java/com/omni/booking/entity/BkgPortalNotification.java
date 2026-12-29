package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 代理人门户订舱站内通知实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_portal_notification")
public class BkgPortalNotification extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String agentCode;
    private String vipCode;
    private Long resId;
    private String action;
    private String title;
    private String content;
    private Integer readFlag;
    @TableLogic
    private Integer deleted;
}
