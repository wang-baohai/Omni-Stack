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
import java.time.LocalDateTime;

/**
 * CBA 装机计划发布主表实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_publish")
public class BkgCbaPublish extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String cbaType;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String airportCode;
    private String actype;
    private LocalDateTime deptTime;
    private String flightRemark;
    private Integer passNum;
    private Integer totalPcs;
    private BigDecimal totalWeight;
    private BigDecimal totalVol;
    private String totalUld;
    private Integer publishCount;
    private BigDecimal loadRatePct;
    private BigDecimal volumeRatePct;
    private Integer overloadWarning;
    private Long operateId;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
