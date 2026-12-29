package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 机场与航站主数据实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_airport")
public class FltAirport extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 机场三字码 */
    private String airportCode;

    /** ICAO 四字码 */
    private String icaoCode;

    /** 机场名称 */
    private String airportName;

    /** 航站中文简称 */
    private String shortName;

    /** 城市三字码 */
    private String cityCode;

    /** 国家二字码 */
    private String countryCode;

    /** 国内 D / 国际 I */
    private String di;

    /** 尺寸计量单位（CM / IN） */
    private String measUnit;

    /** IANA 时区标识（支持自动夏令时，如 Asia/Shanghai、America/Los_Angeles） */
    private String ianaTimezone;

    /** 标准 UTC 偏移分钟数 */
    private Integer utcOffsetMinutes;

    /** 始发站开售小时数 */
    private Integer originSaleHours;

    /** 中转站开售小时数 */
    private Integer transferSaleHours;

    /** 国际站开售小时数 */
    private Integer interSaleHours;

    /** 状态（NORMAL / DISABLED） */
    private String status;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
