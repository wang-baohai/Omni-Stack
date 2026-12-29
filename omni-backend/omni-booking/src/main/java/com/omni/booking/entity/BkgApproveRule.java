package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 舱位自动批复规则实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_approve_rule")
public class BkgApproveRule extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String ruleType;
    private String customerLevel;
    private Integer priority;
    private String depAirportCode;
    private String arrAirportCode;
    private String routeCode;
    private String flightNo;
    private String flightCategory;
    private String actype;
    private String salesPolicyCode;
    private String sphRule;
    private String sph;
    private BigDecimal minWeight;
    private BigDecimal remainWeight;
    private Integer remainWeightRate;
    private String dayLimit;
    private String periodLimit;
    private Integer dayLimitWeightRate;
    private Integer dayLimitVolumeRate;
    private Integer periodLimitWeightRate;
    private Integer periodLimitVolumeRate;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String di;
    private String approveResult;
    private String remarks;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
