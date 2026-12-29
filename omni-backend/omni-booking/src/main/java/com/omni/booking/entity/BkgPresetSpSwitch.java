package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 预设销售开关主表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_preset_sp_switch")
public class BkgPresetSpSwitch extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String switchNo;
    private String depAirportCode;
    private String arrAirportCode;
    private String carrierCodes;
    private String flightNo;
    private String weekdays;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String applyType;
    private String di;
    private String creatorDomain;
    private String status;
    private Integer approvalAttempt;
    private Long workflowModelVersionId;
    private String workflowRequestId;
    private String workflowBusinessKey;
    private String workflowStartStatus;
    private String processInstanceId;
    private LocalDateTime approvedTime;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
