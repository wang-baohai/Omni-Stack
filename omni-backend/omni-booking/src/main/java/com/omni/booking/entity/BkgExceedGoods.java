package com.omni.booking.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 超限大件货物管理实体。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bkg_exceed_goods")
public class BkgExceedGoods extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String awbPrefix;
    private String awbNo;
    private Long resId;
    private String origin;
    private String transfer1;
    private String transfer2;
    private String transfer3;
    private String dest;
    private String carrierCode;
    private String flightNo;
    private LocalDate flightDate;
    private String actype;
    private String dimsDesc;
    private BigDecimal singleMaxWeight;
    private BigDecimal lengthCm;
    private BigDecimal widthCm;
    private BigDecimal heightCm;
    private Integer doorCheckPassed;
    private String doorCheckMessage;
    private Integer ifOpen;
    private String status;
    private String remark;
    @TableLogic private Integer deleted;
}
