package com.omni.crm.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 市场部客户评级实体（支撑航空货运订舱航段客户评级回写）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("crm_customer_rating")
public class CrmCustomerRating extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 代理人结算六字码 */
    private String agentSixCode;

    /** 航站三字码 */
    private String stationCode;

    /** 国际 I / 国内 D */
    private String di;

    /** 评级结果（S / A / B / C） */
    private String ratingResult;

    /** 评级分数 */
    private String ratingScore;

    /** 状态（ACTIVE / INACTIVE） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
