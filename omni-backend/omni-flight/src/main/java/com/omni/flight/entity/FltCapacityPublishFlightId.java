package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 运力发布 FOC 外部 ID 持久映射实体（自增起始值 200000000）。 */
@Data
@TableName("flt_capacity_publish_flight_id")
public class FltCapacityPublishFlightId implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    @TableId(value = "flight_id_wb", type = IdType.AUTO)
    private Long flightIdWb;
    private Long tenantId;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String depAirportCode;
    private String arrAirportCode;
    private LocalDateTime createTime;
}
