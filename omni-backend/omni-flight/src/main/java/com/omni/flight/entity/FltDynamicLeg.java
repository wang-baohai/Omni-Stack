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
 * 中台航班动态航段实体。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("flt_dynamic_leg")
public class FltDynamicLeg extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 关联航班主表 ID */
    private Long flightId;

    /** 承运人二字码 */
    private String carrierCode;

    /** 航班号（不含承运人） */
    private String flightNo;

    /** 当地航班日期 */
    private LocalDate flightDate;

    /** 出发站当地日期 */
    private LocalDate depFlightDateLc;

    /** 到达站当地日期 */
    private LocalDate arrFlightDateLc;

    /** 起飞机场三字码 */
    private String depAirportCode;

    /** 落地机场三字码 */
    private String arrAirportCode;

    /** 航段序号（>1 为中转） */
    private Integer serialNo;

    /** 航段类型（PHYSICAL 物理 / LOGICAL 逻辑经停直售） */
    private String legType;

    /** 起降站序编码（如 12 / 23 / 13） */
    private String seqNo;

    /** 外部多源航段唯一幂等 ID */
    private String sourceSegmentId;

    /** 机型代码（RFS 表示卡班） */
    private String actype;

    /** 飞机注册号 */
    private String aircraftNo;

    /** 宽窄体标识（W 宽体 / N 窄体） */
    private String bodyType;

    /** 是否发生过机型变更（1 是 / 0 否） */
    private Integer hasActypeChange;

    /** 客货机分类（C 货机 / P 客机 / T 卡班） */
    private String flightCategory;

    /** 航班状态（NORMAL / DELAYED / WARNING / DIVERTED / RETURNED / DEPARTED / ARRIVED / CANCEL） */
    private String flightStatus;

    /** 国内 D / 国际 I */
    private String di;

    /** 计划起飞时间（当地） */
    private LocalDateTime planDepTimeLc;

    /** 计划到达时间（当地） */
    private LocalDateTime planArrTimeLc;

    /** 计划起飞时间（UTC） */
    private LocalDateTime planDepTimeUtc;

    /** 计划到达时间（UTC） */
    private LocalDateTime planArrTimeUtc;

    /** 预计起飞时间（当地） */
    private LocalDateTime estDepTimeLc;

    /** 预计到达时间（当地） */
    private LocalDateTime estArrTimeLc;

    /** 预计起飞时间（UTC） */
    private LocalDateTime estDepTimeUtc;

    /** 预计到达时间（UTC） */
    private LocalDateTime estArrTimeUtc;

    /** 实际起飞时间（当地） */
    private LocalDateTime realDepTimeLc;

    /** 实际到达时间（当地） */
    private LocalDateTime realArrTimeLc;

    /** 实际起飞时间（UTC） */
    private LocalDateTime realDepTimeUtc;

    /** 实际到达时间（UTC） */
    private LocalDateTime realArrTimeUtc;

    /** 出发站时区偏移（如 +0800） */
    private String depTimeZone;

    /** 到达站时区偏移（如 -0800） */
    private String arrTimeZone;

    /** 是否共享航段（1 是 / 0 否） */
    private Integer isSharedLeg;

    /** 是否人工调度锁定（1 是 / 0 否） */
    private Integer isManualLock;

    /** 代码共享航班号列表 */
    private String shareFlightNos;

    /** 出发航站楼 */
    private String deptTerminal;

    /** 到达航站楼 */
    private String destTerminal;

    /** 延误原因代码 */
    private String delayReasonCode;

    /** 延误原因描述 */
    private String delayReason;

    /** 取消原因描述 */
    private String cancelReason;

    /** 数据来源（MANUAL / SCHEDULE / FOC / AOC / PLAN） */
    private String dataSource;

    /** 外部报文累计接收次数 */
    private Integer recCount;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
