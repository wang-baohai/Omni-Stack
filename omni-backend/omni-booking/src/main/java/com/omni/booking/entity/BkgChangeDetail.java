package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 订舱变更字段差异明细实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_change_detail")
public class BkgChangeDetail extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long changeId;
    private Long resId;
    private Long segmentId;
    private String fieldName;
    private String oldValue;
    private String newValue;
    @TableLogic
    private Integer deleted;
}
