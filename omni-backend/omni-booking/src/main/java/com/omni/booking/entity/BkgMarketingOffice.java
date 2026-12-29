package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 航空货运营销营业点实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_marketing_office")
public class BkgMarketingOffice extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long deptId;
    private String officeCode;
    private String officeName;
    private String cityCode;
    private String adminCities;
    private String di;
    private String status;
    @TableLogic private Integer deleted;
}
