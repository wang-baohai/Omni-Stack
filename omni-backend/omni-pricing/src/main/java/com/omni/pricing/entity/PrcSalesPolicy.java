package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 销售政策主数据实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_sales_policy")
public class PrcSalesPolicy extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 销售政策代码 */
    private String salesPolicyCode;

    /** 销售政策名称 */
    private String salesPolicyName;

    /** 销售政策英文名 */
    private String salesPolicyNameEn;

    /** 政策类型（Standard 基础政策 / Contract 协议政策） */
    private String policyType;

    /** 适用范围（112 / SPA） */
    private String applyType;

    /** 是否要求填写限制数（1 是 / 0 否） */
    private Integer requireLimitFlag;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
