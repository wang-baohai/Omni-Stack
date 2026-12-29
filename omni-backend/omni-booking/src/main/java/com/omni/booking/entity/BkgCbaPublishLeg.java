package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * CBA 装机计划发布航段汇总实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_publish_leg")
public class BkgCbaPublishLeg extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long pubId;
    private String oriAirportCode;
    private String destiAirportCode;
    private String legRemark;
    private Integer totalPcs;
    private BigDecimal totalWeight;
    private BigDecimal totalVol;
    private String totalUld;
}
