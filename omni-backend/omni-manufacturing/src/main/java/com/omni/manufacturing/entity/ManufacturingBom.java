package com.omni.manufacturing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * BOM 版本。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("manufacturing_bom")
public class ManufacturingBom extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private String bomNo;
    private Long productSkuId;
    private String productSkuCode;
    private String productSkuName;
    private Integer versionNo;
    private BigDecimal outputQty;
    private String unit;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private String status;
    private String requestId;
    private LocalDateTime publishedTime;
    private Long publishedBy;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
