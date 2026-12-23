package com.omni.finance.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.omni.common.core.model.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 信控额度/临时额度调整申请单。
 *
 * @author Omni-Stack Team
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("fin_credit_limit_request")
public class FinCreditLimitRequest extends BaseEntity {

    @Serial private static final long serialVersionUID = 1L;
    /** 租户 ID。 */
    private Long tenantId;
    /** 申请单号。 */
    private String requestNo;
    /** 资金池 ID。 */
    private Long poolId;
    /** 资金池法人编码（数据权限）。 */
    private String legalEntityCode;
    /** 调整类型：CREDIT_LIMIT/TEMP_LIMIT/DEPOSIT/GUARANTEE/RECHARGE。 */
    private String adjustType;
    /** 调整增量。 */
    private BigDecimal deltaAmount;
    /** 目标金额。 */
    private BigDecimal targetAmount;
    /** 临时额度到期时间。 */
    private LocalDateTime expireTime;
    /** 申请原因。 */
    private String reason;
    /** 状态：DRAFT/APPROVING/APPROVED/REJECTED/CANCELLED。 */
    private String status;
    /** Workflow 启动请求幂等键。 */
    private String workflowRequestId;
    /** Workflow 业务键。 */
    private String workflowBusinessKey;
    /** 流程实例 ID。 */
    private String processInstanceId;
    /** 申请人用户 ID（数据权限与 SoD）。 */
    private Long requesterUserId;
    /** 申请人主组织 ID（数据权限）。 */
    private Long requesterUnitId;
    /** 乐观锁版本。 */
    @Version private Integer version;
    /** 逻辑删除标记。 */
    @TableLogic private Integer deleted;
}
