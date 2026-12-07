package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 账簿期初切换冻结、验收及启用记录。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_opening_cutover")
public class FinOpeningCutover extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String cutoverKey;
    private LocalDate openingDate;
    private String freezeRef;
    private String status;
    private String manifestSha256;
    private String reviewJson;
    private String activatedBy;
    private LocalDateTime activatedAt;
}
