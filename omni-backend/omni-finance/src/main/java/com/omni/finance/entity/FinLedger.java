package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/** 财务账簿。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_ledger")
public class FinLedger extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private String ledgerCode;
    private String ledgerName;
    private String legalEntityCode;
    private String baseCurrency;
    private Integer status;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
