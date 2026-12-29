package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 包舱航班配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_charter_cabin")
public class BkgCharterCabin extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String carrierCode;
    private String flightNo;
    private String depAirportCode;
    private String arrAirportCode;
    private String charterCompany;
    private Long companyId;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
