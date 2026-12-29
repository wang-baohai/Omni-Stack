package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** CBA 航班备注实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cba_flight_remark")
public class BkgCbaFlightRemark extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String origin;
    private String dest;
    private String remarkType;
    private String remark;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
