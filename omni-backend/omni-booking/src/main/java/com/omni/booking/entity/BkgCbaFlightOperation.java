package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** CBA 装机计划操作台账实体（PUB/PRT/CRT/SAV/SOR）。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_flight_operation")
public class BkgCbaFlightOperation extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String airportCode;
    private String cbaType;
    private String operateType;
    private Integer operateCount;
    private String operatorBy;
    private LocalDateTime operateTime;
    private String remark;
}
