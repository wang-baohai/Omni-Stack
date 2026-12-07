package com.omni.project.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 项目。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prj_project")
public class Project extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private String legalEntityCode;
    private String projectCode;
    private String projectName;
    private Long ownerUserId;
    private Long ownerUnitId;
    private LocalDate startDate;
    private LocalDate endDate;
    private String currencyCode;
    private String status;
    private String requestId;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
