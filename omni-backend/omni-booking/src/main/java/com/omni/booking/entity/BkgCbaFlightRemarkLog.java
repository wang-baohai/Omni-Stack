package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** CBA 备注变更审计日志实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_flight_remark_log")
public class BkgCbaFlightRemarkLog extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long remarkId;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String origin;
    private String dest;
    private String remarkType;
    private String oldRemark;
    private String newRemark;
    private String operatorBy;
    private LocalDateTime operateTime;
}
