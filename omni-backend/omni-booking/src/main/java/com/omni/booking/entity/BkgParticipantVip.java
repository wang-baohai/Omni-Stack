package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 代理人-大客户 VIP 授权关系实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_participant_vip")
public class BkgParticipantVip extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String agentCode;
    private String vipCode;
    private String vipName;
    private String di;
    private String cityCode;
    private String status;
    @TableLogic private Integer deleted;
}
