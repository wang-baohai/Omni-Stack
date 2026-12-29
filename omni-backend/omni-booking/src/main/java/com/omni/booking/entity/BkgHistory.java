package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 订舱业务快照操作流水实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_history")
public class BkgHistory extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long resId;
    private Long operateSegmentId;
    private String action;
    private String beforeJson;
    private String afterJson;
    private String operatorBy;
    private LocalDateTime operateTime;
}
