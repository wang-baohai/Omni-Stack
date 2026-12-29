package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 机型可用与结算板箱配置实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_actype_uld")
public class BkgActypeUld extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String actype;
    private String uldType;
    private String uldCategory;
    private Integer isReqAllowed;
    private Integer isBlnAllowed;
    private Integer displayOrder;
    private String status;
    @TableLogic private Integer deleted;
}
