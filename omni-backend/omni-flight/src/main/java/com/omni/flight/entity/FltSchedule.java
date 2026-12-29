package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 班期计划主表实体（支持 OWN 自有正班 / SPA 外航联运 / RFS 卡班）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_schedule")
public class FltSchedule extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 班期类型（OWN/SPA/RFS） */
    private String schType;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号 */
    private String flightNo;

    /** 国内 D / 国际 I */
    private String di;

    /** 运力分类（P客机/C货机/T卡班） */
    private String flightCategory;

    /** 计划航程（如 PVG-LAX） */
    private String planVoyage;

    /** 机型组 */
    private String actypeGroup;

    /** 默认执飞机号 */
    private String defaultAircraftNo;

    /** 计划生效日期 */
    private LocalDate planStartDate;

    /** 计划失效日期（为空表示长期有效） */
    private LocalDate planEndDate;

    /** 周班期位图（1-7 无重复，如 1357） */
    private String weekDays;

    /** 是否纳入定时自动排班（1是/0否） */
    private Integer isAutoGenerate;

    /** 是否启用（1启用/0停用） */
    private Integer valid;

    /** 备注 */
    private String remarks;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
