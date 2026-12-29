package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 112 运单票证池号段实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_awb_stock_range")
public class PrcAwbStockRange extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 运单前缀（如 112） */
    private String awbPrefix;

    /** 7 位起始票号 */
    private Integer ticketFrom;

    /** 7 位结束票号 */
    private Integer ticketTo;

    /** 代理人结算六字码 */
    private String agentSixCode;

    /** 代理人 IATA 代码 */
    private String iataCode;

    /** 国内 D / 国际 I */
    private String di;

    /** 状态（ACTIVE / FROZEN） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
