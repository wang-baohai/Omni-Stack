package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 整板整箱 BUP 协议授权实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_license_agreement")
public class BkgLicenseAgreement extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String participantCode;
    private String agreementCode;
    private String carrierCode;
    private String depAirportCode;
    private String arrAirportCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String status;
    @TableLogic private Integer deleted;
}
