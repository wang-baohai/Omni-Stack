package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 货站模拟拉货库存运单明细实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_cargo_stock_awb")
public class BkgCargoStockAwb extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long stockUldId;
    private Long resId;
    private String awbPrefix;
    private String awbNo;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String depAirportCode;
    private String arrAirportCode;
    private Integer stockPieces;
    private BigDecimal stockWeight;
    private BigDecimal unitPrice;
    @TableLogic
    private Integer deleted;
}
