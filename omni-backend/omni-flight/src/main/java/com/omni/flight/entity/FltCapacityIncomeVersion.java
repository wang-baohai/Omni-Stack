package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/** 年度收益运力预测版本实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_capacity_income_version")
public class FltCapacityIncomeVersion extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String versionNo;
    private Integer planYear;
    private Integer totalRoutes;
    private String routesForecastJson;
    private LocalDateTime publishTime;
    @TableLogic private Integer deleted;
}
