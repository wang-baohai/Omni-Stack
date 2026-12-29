package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 订舱航班舱位配额实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_flight_quota")
public class BkgFlightQuota extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long dynamicLegId;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String depAirportCode;
    private String arrAirportCode;
    private String voyage;
    private Integer serialNo;
    private Integer isTransfer;
    private String actype;
    private String aircraftNo;
    private String flightCategory;
    private String di;
    private LocalDateTime planDepTimeLc;
    private LocalDateTime planArrTimeLc;
    private BigDecimal maxWeight;
    private BigDecimal maxVolume;
    private String maxSource;
    private Integer passengerNum;
    private BigDecimal baggageWeight;
    private BigDecimal baggageVolume;
    private Integer isInit;
    private Integer isUsedSp;
    private Integer cbaSent;
    private Integer isManualLock;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
