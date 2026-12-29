package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 航班动态字段级变更审计日志实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_dynamic_change_log")
public class FltDynamicChangeLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联航班主表 ID */
    private Long flightId;

    /** 关联动态航段 ID */
    private Long dynamicLegId;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号 */
    private String flightNo;

    /** 航班日期 */
    private LocalDate flightDate;

    /** 出发机场三字码 */
    private String depAirportCode;

    /** 到达机场三字码 */
    private String arrAirportCode;

    /** 国内 D / 国际 I */
    private String di;

    /** 变更代码逗号列表（CREATE/ACTYPE_CHANGE/TIME_CHANGE/STATUS_CHANGE/CANCEL/RECOVER） */
    private String changeCodes;

    /** 字段前后对比 JSON */
    private String diffJson;

    /** 数据来源 */
    private String dataSource;

    /** 操作人 */
    private String operateBy;

    /** 操作时间 */
    private LocalDateTime operateTime;
}
