package com.omni.hr.service;

import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.hr.dto.HrDtos;

/** 按已批准工资批次保存、传输及恢复原财务交接。 */
public interface HrPayrollHandoffService {

    /**
     * 执行或恢复已绑定的工资交接。
     *
     * @param identity 已通过 HR 权限检查的操作身份
     * @param batchId 工资批次 ID
     * @param actionId 原交接动作
     * @return 同一动作的财务交接结果
     */
    HrDtos.PayrollHandoffView handoff(ServiceRequestIdentity identity, Long batchId, String actionId);

    /** 查询并核对原工资交接动作的财务状态。 */
    HrDtos.PayrollPaymentStatus paymentStatus(ServiceRequestIdentity identity, Long batchId);
}
