package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/** 包车调度关联运单实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_truck_waybill")
public class BkgTruckWaybill extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long truckId;
    private String awbPrefix;
    private String awbNo;
    private Long resId;
    private LocalDateTime awbUpdateTime;
    @TableLogic private Integer deleted;
}
