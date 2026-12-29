package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * IATA 航季主表实体（S 夏秋 / W 冬春）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_season")
public class FltSeason extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 航季类型（S 夏秋 / W 冬春） */
    private String seaType;

    /** 航季年份 */
    private Integer seaYear;

    /** 航季编码（如 S26 / W26） */
    private String seasonSession;

    /** 航季开始日期 */
    private LocalDate startDate;

    /** 航季结束日期 */
    private LocalDate endDate;

    /** 备注 */
    private String remarks;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
