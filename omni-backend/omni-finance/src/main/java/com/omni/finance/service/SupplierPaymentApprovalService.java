package com.omni.finance.service;

import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.PaymentDtos;
import com.omni.finance.entity.FinPayment;

/** 供应商付款的冻结申请与 Workflow 回执。 */
public interface SupplierPaymentApprovalService {

    /**
     * 按稳定的动作键提交或恢复已有申请。
     *
     * @param tenantId 当前租户
     * @param paymentId 付款 ID
     * @param request 提交请求
     * @return 当前付款状态
     */
    FinPayment submit(Long tenantId, Long paymentId, PaymentDtos.SubmitRequest request);

    /**
     * 核对被授权用户及其财务法人范围，返回权威法人 ID。
     *
     * @param tenantId 当前租户
     * @param userId 可信用户
     * @param entityCode 法人编码
     * @return 法人 ID
     */
    Long requireScope(Long tenantId, Long userId, String entityCode);

    /**
     * 在锁定的付款上校验当前批准快照及独立出纳。
     *
     * @param payment 已锁定的付款
     * @param cashierId 可信执行人
     * @param legalEntityId 当前授权的法人 ID
     * @param bankAccountCode 执行请求的银行科目
     */
    void requireExecution(FinPayment payment, Long cashierId, Long legalEntityId, String bankAccountCode);

    /**
     * 查询源单当前审批摘要。
     *
     * @param payment 已授权读取的付款
     * @return 当前审批摘要，没有申请时返回 null
     */
    PaymentDtos.ApprovalView view(FinPayment payment);

    /**
     * 接收可信 Workflow 完成回执并更新相应付款审批状态。
     *
     * @param event 完成事件
     */
    void complete(WorkflowStartClient.ProcessCompletedEvent event);
}
