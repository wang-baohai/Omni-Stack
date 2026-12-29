package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 订舱业务运行控制开关实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_config_flag")
public class BkgConfigFlag extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String flagKey;
    private String flagName;
    private Integer enabled;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String description;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
