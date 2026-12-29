package com.omni.pricing.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 运价多态分组主表实体（机场/品名特货/代理/航班/板箱/国家/大区）。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("prc_group")
public class PrcGroup extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 租户 ID */
    private Long tenantId;

    /** 分组类型（AIRPORT/CARGO/AGENT/FLIGHT/ULD/COUNTRY/REGION） */
    private String groupType;

    /** 分组编码 */
    private String groupCode;

    /** 分组名称 */
    private String groupName;

    /** 匹配模式（INCLUDE 包含 / EXCLUDE 排除） */
    private String matchMode;

    /** 被协议或规则引用计数（>0 禁止修改编码/模式或删除） */
    private Integer refCount;

    /** 状态（ACTIVE / DISABLED） */
    private String status;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    @Version
    private Integer version;

    /** 逻辑删除标志 */
    @TableLogic
    private Integer deleted;
}
