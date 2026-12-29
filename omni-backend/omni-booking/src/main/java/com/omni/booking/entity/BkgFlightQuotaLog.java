package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 航段级舱位初始化明细日志实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_flight_quota_log")
public class BkgFlightQuotaLog extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String batchNo;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String depAirportCode;
    private String arrAirportCode;
    private String logType;
    private String status;
    private String remark;
}
