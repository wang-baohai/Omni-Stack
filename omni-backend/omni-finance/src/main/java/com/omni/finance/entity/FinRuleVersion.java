package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/** 财务规则版本。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_rule_version")
public class FinRuleVersion extends BaseEntity {
    @Serial private static final long serialVersionUID = 1L;
    private Long tenantId;
    private Long ledgerId;
    private String ruleCode;
    private Integer versionNo;
    private LocalDate effectiveFrom;
    private String status;
    @Version private Integer version;
    @TableLogic private Integer deleted;
}
