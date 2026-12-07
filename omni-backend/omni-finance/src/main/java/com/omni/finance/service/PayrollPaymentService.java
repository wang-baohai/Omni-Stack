package com.omni.finance.service;

import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.PayrollPaymentDtos;

import java.util.List;

/** 工资计提后按已批准净额办理单次付款。 */
public interface PayrollPaymentService {
    /** 列出当前出纳或申请人有权查看的同法人批次。 */
    List<PayrollPaymentDtos.View> list(String legalEntityCode);

    /** 将原 C-19 批次锁到固定付款审批版本。 */
    PayrollPaymentDtos.View submit(Long id, PayrollPaymentDtos.Submit request);

    /** 验证并应用独立付款审批的原回执。 */
    void complete(WorkflowStartClient.ProcessCompletedEvent event);

    /** 在同一本地事务写入批次出款、凭证与银行出账。 */
    PayrollPaymentDtos.View confirm(Long id, PayrollPaymentDtos.Confirm request);

    /** 按 HR 原批次和交接动作查最小状态。 */
    PayrollPaymentDtos.HandoffStatus handoffStatus(Long tenantId, String batchKey, String handoffActionId);
}
