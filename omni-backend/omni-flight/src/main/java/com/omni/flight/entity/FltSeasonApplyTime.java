package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalTime;

/**
 * 航权经停时刻明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_apply_time")
public class FltSeasonApplyTime extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联航权申请 ID */
    private Long applyId;

    /** 航站序号 */
    private Integer serialNo;

    /** 机场三字码 */
    private String airportCode;

    /** 经停类型（S 始发 / T 经停 / E 终点 / V 折返） */
    private String transType;

    /** 出港时刻 */
    private LocalTime deptTime;

    /** 进港时刻 */
    private LocalTime arrTime;

    /** 进港跨天偏移 */
    private Integer ioADay;

    /** 出港跨天偏移 */
    private Integer ioDDay;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
