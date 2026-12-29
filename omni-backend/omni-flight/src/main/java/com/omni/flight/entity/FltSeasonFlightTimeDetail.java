package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalTime;

/**
 * 国内航班时刻结果明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season_flight_time_detail")
public class FltSeasonFlightTimeDetail extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联国内时刻主表 ID */
    private Long fltTimeId;

    /** 航段序号 */
    private Integer legSeq;

    /** 起飞机场 */
    private String depAirportCode;

    /** 落地机场 */
    private String arrAirportCode;

    /** 北京时间起飞 */
    private LocalTime stdTimeBjs;

    /** 北京时间到达 */
    private LocalTime staTimeBjs;

    /** UTC 起飞 */
    private LocalTime stdTimeUtc;

    /** UTC 到达 */
    private LocalTime staTimeUtc;

    /** 跨天数 */
    private Integer isCross;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
