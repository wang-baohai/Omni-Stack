package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 航段销售开关实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_flight_sp_sale")
public class BkgFlightSpSale extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long flightQuotaId;
    private String applyType;
    private String salesPolicyCode;
    private Long presetDetailId;
    private LocalDateTime saleStartTime;
    private LocalDateTime bookingEffective;
    private LocalDateTime bookingDeadline;
    private Integer isOriginStation;
    private String status;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
