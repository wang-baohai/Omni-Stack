package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 预设销售开关明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_preset_sp_switch_detail")
public class BkgPresetSpSwitchDetail extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long presetSwitchId;
    private String salesPolicyCode;
    private String saleStatus;
    private Integer saleStartHours;
    private Integer bookingBeginDays;
    @TableLogic
    private Integer deleted;
}
