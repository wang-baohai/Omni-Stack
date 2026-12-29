package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 拉货补运板箱头表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_pull_goods_uld")
public class BkgPullGoodsUld extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String boardNo;
    private String uldType;
    private BigDecimal boardWeight;
    private String depAirportCode;
    private String arrAirportCode;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
