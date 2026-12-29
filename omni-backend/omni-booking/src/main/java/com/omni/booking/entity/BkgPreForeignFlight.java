package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 外航预置白名单实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_pre_foreign_flight")
public class BkgPreForeignFlight extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String carrierCode;
    private String flightNo;
    private String origin;
    private String dest;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String status;
    @TableLogic private Integer deleted;
}
