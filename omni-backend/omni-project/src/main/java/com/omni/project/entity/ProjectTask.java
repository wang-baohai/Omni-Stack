package com.omni.project.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 项目任务。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prj_task")
public class ProjectTask extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long tenantId;
    private Long projectId;
    private String taskCode;
    private String taskName;
    private Long assigneeUserId;
    private BigDecimal plannedHours;
    private String status;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
}
