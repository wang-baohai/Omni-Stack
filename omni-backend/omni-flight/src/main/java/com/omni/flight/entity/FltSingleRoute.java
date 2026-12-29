package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * O&amp;D 单航线直达运力覆盖索引实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_single_route")
public class FltSingleRoute extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 出发机场三字码 */
    private String depAirportCode;

    /** 出发城市三字码 */
    private String depCityCode;

    /** 出发国家二字码 */
    private String depCountryCode;

    /** 到达机场三字码 */
    private String arrAirportCode;

    /** 到达城市三字码 */
    private String arrCityCode;

    /** 到达国家二字码 */
    private String arrCountryCode;

    /** 国内 D / 国际 I */
    private String di;

    /** 覆盖承运人逗号集合 */
    private String carrierCodes;

    /** 覆盖机型逗号集合 */
    private String actypes;

    /** 覆盖最早生效日期 */
    private LocalDate effectiveDate;

    /** 覆盖最晚失效日期 */
    private LocalDate expireDate;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
