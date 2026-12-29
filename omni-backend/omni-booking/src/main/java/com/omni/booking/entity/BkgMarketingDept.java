package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 航空货运营销大区/营业部实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_marketing_dept")
public class BkgMarketingDept extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String deptCode;
    private String deptName;
    private String regionType;
    private String status;
    @TableLogic private Integer deleted;
}
