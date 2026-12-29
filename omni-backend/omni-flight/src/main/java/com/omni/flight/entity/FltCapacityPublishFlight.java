package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 运力发布航班明细实体。 */
@Data
@TableName("flt_capacity_publish_flight")
public class FltCapacityPublishFlight implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    @TableId(type = IdType.AUTO) private Long id;
    private Long tenantId;
    private Long planId;
    private Long flightIdWb;
    private String acNo;
    private String acType;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private LocalDate flightSegDate;
    private String depAirportCode;
    private String arrAirportCode;
    private String dri;
    private LocalDateTime depTimeBj;
    private LocalDateTime arrTimeBj;
    private LocalDateTime depTimeUtc;
    private LocalDateTime arrTimeUtc;
    private LocalDateTime depTimeLc;
    private LocalDateTime arrTimeLc;
    private String adjustType;
    private Integer publishCount;
    private String fltRoute;
    private String baseAirport;
    private Integer publishResult;
    private String publishResultReason;
    @TableLogic private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
