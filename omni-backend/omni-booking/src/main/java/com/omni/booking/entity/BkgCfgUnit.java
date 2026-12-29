package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 国家计量单位配置实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cfg_unit")
public class BkgCfgUnit extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String countryCode;
    private String measUnit;
    private String volUnit;
    private LocalDate effectiveDate;
    private String status;
    @TableLogic private Integer deleted;
}
