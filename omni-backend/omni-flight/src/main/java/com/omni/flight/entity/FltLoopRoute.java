package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 航季闭环航线配置实体（2~6 段首尾闭环）。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_loop_route")
public class FltLoopRoute extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String flightSession;
    private String loopCode;
    private String regionCode;
    private String firstFlightNo;
    private LocalDate startDate;
    private LocalDate endDate;
    private String legsJson;
    @TableLogic private Integer deleted;
}
