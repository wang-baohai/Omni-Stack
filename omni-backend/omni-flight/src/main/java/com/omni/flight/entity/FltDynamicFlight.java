package com.omni.flight.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * SSOT 航班动态主表实体（整航班聚合根）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_dynamic_flight")
public class FltDynamicFlight extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号 */
    private String flightNo;

    /** 航班起始日期（当地） */
    private LocalDate flightDate;

    /** 始发机场三字码 */
    private String oriAirportCode;

    /** 终到机场三字码 */
    private String destAirportCode;

    /** 完整航程（如 PVG-PEK-FRA） */
    private String voyage;

    /** 机型组 */
    private String actypeGroup;

    /** 航班性质（N正班/J加班/B包机/D调机/A补班/T救灾） */
    private String flightType;

    /** 运力类型（P客机/C货机/T卡班） */
    private String loadType;

    /** 国内 D / 国际 I */
    private String di;

    /** 整航班归并状态 */
    private String wholeStatus;

    /** 是否 SPA 外航联运（1是/0否） */
    private Integer isSpa;

    /** 是否人工调度锁定（1是/0否） */
    private Integer isManualLock;

    /** 数据来源（MANUAL/SCHEDULE/FOC/AOC/PLAN） */
    private String dataSource;

    /** 最近上游同步时间 */
    private LocalDateTime lastSourceTime;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
