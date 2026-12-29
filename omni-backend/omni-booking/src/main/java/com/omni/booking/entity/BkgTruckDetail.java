package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 包车车型数量明细实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_truck_detail")
public class BkgTruckDetail extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long truckId;
    private String truckType;
    private Integer truckNum;
    @TableLogic private Integer deleted;
}
