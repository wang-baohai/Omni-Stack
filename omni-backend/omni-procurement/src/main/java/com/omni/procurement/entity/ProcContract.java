package com.omni.procurement.entity;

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
 * 采购合同。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("proc_contract")
public class ProcContract extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String contractNo;
    private String contractName;
    private Long supplierId;
    private String legalEntityCode;
    private String currencyCode;
    private BigDecimal totalLimit;
    private LocalDate validFrom;
    private LocalDate validTo;
    private String terms;
    private String status;
    private Long ownerUserId;
    private Long ownerUnitId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
