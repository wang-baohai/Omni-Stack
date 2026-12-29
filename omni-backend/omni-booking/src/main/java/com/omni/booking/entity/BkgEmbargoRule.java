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
 * 禁运规则配置实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_embargo_rule")
public class BkgEmbargoRule extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String ruleName;
    private String airportCodes;
    private String carrierCode;
    private String flightNo;
    private String actype;
    private String aircraftNo;
    private String commodityCode;
    private String sphcd;
    private String applySplGroupCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String reason;
    private String embargoMessage;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
