package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * CBA 与 IATA FBL 报文发送日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_msg_log")
public class BkgCbaMsgLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long pubId;
    private String messageType;
    private String cbaType;
    private String operateType;
    private String acceptHost;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String airportCode;
    private String legDepAirport;
    private String legArrAirport;
    private String sendSeq;
    private String fblText;
    private String sendResult;
    private String sendResultRemark;
    private String sendBy;
    private LocalDateTime sendTime;
}
