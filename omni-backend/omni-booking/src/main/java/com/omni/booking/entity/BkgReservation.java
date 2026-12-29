package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 订舱基本信息主表实体（聚合根）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_reservation")
public class BkgReservation extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String reservationNo;
    private String awbPrefix;
    private String awbNo;
    private String awbType;
    private Long parentResId;
    private String bookedFrom;
    private Long agentPartnerId;
    private String ownParticipantCode;
    private String accAgentCode;
    private String vipParticipantCode;
    private String origin;
    private String transfer1;
    private String transfer2;
    private String transfer3;
    private String dest;
    private String di;
    private Integer pieces;
    private BigDecimal weight;
    private BigDecimal chargeWeight;
    private BigDecimal volume;
    private String dimsDesc;
    private String measUnit;
    private String density;
    private String commodityCode;
    private String cargoDesc;
    private String sphcd;
    private String uldFlag;
    private String productCode;
    private String salesPolicyCode;
    private String limitFlag;
    private BigDecimal ratePrice;
    private BigDecimal fee;
    private String remarks;
    private Long ownerUserId;
    private Long ownerUnitId;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;
}
