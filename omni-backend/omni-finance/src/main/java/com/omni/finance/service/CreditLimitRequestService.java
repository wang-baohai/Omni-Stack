package com.omni.finance.service;

import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.CreditDtos;

import java.util.List;

/**
 * 信控额度/临时额度调整审批服务。
 *
 * @author Omni-Stack Team
 */
public interface CreditLimitRequestService {

    /** 提交额度调整申请并发起 Workflow 审批（调用方负责提前校验数据范围或经由细粒度入口调用）。 */
    CreditDtos.LimitRequestView submit(CreditDtos.LimitAdjustRequest request);

    /** 提交临时额度申请（绑定 {@code finance:credit:temp-limit} 数据权限范围）。 */
    CreditDtos.LimitRequestView submitTempLimit(CreditDtos.LimitAdjustRequest request);

    /** 提交预收充值审批申请（绑定 {@code finance:credit:recharge} 数据权限范围）。 */
    CreditDtos.LimitRequestView submitRechargeLimit(CreditDtos.LimitAdjustRequest request);

    /** 提交固定/押金/担保额度调整申请（绑定 {@code finance:credit:manage} 数据权限范围）。 */
    CreditDtos.LimitRequestView submitManageLimit(CreditDtos.LimitAdjustRequest request);

    /** 查询额度调整申请列表。 */
    List<CreditDtos.LimitRequestView> list(Long poolId);

    /** 消费 Workflow 完成事件并落账。 */
    void complete(WorkflowStartClient.ProcessCompletedEvent event);
}
