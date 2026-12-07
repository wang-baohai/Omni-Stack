package com.omni.crm.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * CRM 商机内部摘要（C-06）。
 *
 * @author Omni-Stack Team
 */
@Data
public class OpportunityInternalSummary implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    private Long id;
    private String opportunityNo;
    private String name;
    private Long customerId;
    private String status;
    private Long stageId;
    private Integer version;
    private BigDecimal amount;
    private String currencyCode;
    private Long ownerUserId;
    private Long ownerUnitId;
}
