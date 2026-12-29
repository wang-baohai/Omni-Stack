package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 舱位初始化任务日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_flight_init_log")
public class BkgFlightInitLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String batchNo;
    private String triggerMode;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer totalCount;
    private Integer handledCount;
    private Integer createdCount;
    private Integer updatedCount;
    private Integer ignoredCount;
    private Integer failedCount;
    private String status;
    private String remark;
}
