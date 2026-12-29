package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 卡车包车调度主表实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_truck")
public class BkgTruck extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String truckNo;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String depAirportCode;
    private String arrAirportCode;
    private Integer truckTotal;
    private LocalDateTime dispatchTime;
    private String status;
    private String remark;
    @TableLogic private Integer deleted;
}
