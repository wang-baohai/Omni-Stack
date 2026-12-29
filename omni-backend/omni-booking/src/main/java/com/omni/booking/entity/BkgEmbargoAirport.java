package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 航站级禁运规则实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_embargo_airport")
public class BkgEmbargoAirport extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String embargoAirportCode;
    private String applySplGroupCode;
    private String applySplCode;
    private String applyCommodityCode;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String embargoMessage;
    private String status;
    @TableLogic private Integer deleted;
}
