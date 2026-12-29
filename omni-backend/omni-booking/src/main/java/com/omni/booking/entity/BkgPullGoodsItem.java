package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 拉货补运明细实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_pull_goods_item")
public class BkgPullGoodsItem extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long uldId;
    private String boardNo;
    private Long resId;
    private String awbPrefix;
    private String awbNo;
    private String origCarrierCode;
    private String origFlightNo;
    private LocalDate origFlightDate;
    private String depAirportCode;
    private String arrAirportCode;
    private Integer pieces;
    private BigDecimal weight;
    private String repCarrierCode;
    private String repFlightNo;
    private LocalDate repFlightDate;
    private Integer repPieces;
    private BigDecimal repWeight;
    private BigDecimal fee;
    private LocalDateTime dwTime;
    @TableLogic private Integer deleted;
}
