package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 客货机航班变动成本实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_flight_cost")
public class PrcFlightCost extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号 */
    private String flightNo;

    /** 航班日期 */
    private LocalDate flightDate;

    /** 起飞机场三字码 */
    private String depAirportCode;

    /** 机型 */
    private String actype;

    /** 吨公里运价基线 */
    private BigDecimal quotaFlightChargeT1;

    /** 变动成本小计（万元） */
    private BigDecimal chargeSubtotal;

    /** 可变成本小计 */
    private BigDecimal varCostSubtotal;

    /** 利润小计 */
    private BigDecimal profitSubtotal;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
