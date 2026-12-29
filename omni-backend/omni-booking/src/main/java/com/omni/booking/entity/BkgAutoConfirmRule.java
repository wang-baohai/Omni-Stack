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
 * 航站自动批舱细则实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_auto_confirm_rule")
public class BkgAutoConfirmRule extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String depAirportCode;
    private String arrAirportCode;
    private String applyFlightNo;
    private String excludeFlightNo;
    private String applySplCode;
    private String applyCommodityCode;
    private String salesPolicyCode;
    private String participantAgentCode;
    private String productCode;
    private Integer priority;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String remark;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
