package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 包舱公司主表实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_charter_company")
public class BkgCharterCompany extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String companyCode;
    private String companyName;
    private String contactName;
    private String contactPhone;
    private String status;
    @TableLogic private Integer deleted;
}
