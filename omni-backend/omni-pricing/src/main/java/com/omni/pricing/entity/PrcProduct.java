package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 货运在线产品实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_product")
public class PrcProduct extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 产品代码 */
    private String productCode;

    /** 产品中文名 */
    private String productName;

    /** 产品英文名 */
    private String productNameEn;

    /** 航程到允许航班号映射 JSON（空表示全航班允许） */
    private String allowedVoyageFlightsJson;

    /** 允许特货代码（逗号分隔，空表示不限） */
    private String allowedSplCodes;

    /** 允许品名代码（逗号分隔，空表示不限） */
    private String allowedCommodities;

    /** 状态（ONLINE / OFFLINE） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
