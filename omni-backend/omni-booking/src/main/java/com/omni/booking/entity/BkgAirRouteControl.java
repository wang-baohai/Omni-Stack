package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 航线管辖与航控主控城市配置实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_air_route_control")
public class BkgAirRouteControl extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String depAirportCode;
    private String arrAirportCode;
    private String controlCityCode;
    private String di;
    private LocalDate effectiveDate;
    private LocalDate expireDate;
    private String status;
    @TableLogic private Integer deleted;
}
