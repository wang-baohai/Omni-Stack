package com.omni.finance.service;

import com.omni.finance.dto.BudgetDtos;

import java.util.List;

/**
 * 预算服务。
 *
 * @author Omni-Stack Team
 */
public interface BudgetService {

    /**
     * 创建或更新预算。
     *
     * @param tenantId 租户 ID
     * @param command 预算命令
     * @return 预算视图
     */
    BudgetDtos.BudgetView save(Long tenantId, BudgetDtos.BudgetCmd command);

    /**
     * 查询期间预算。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间
     * @return 预算列表
     */
    List<BudgetDtos.BudgetView> list(Long tenantId, String periodCode);

    /**
     * 占用预算。
     *
     * @param tenantId 租户 ID
     * @param command 承诺命令
     * @return 承诺视图
     */
    BudgetDtos.CommitmentView commit(Long tenantId, BudgetDtos.CommitCmd command);

    /**
     * 释放预算。
     *
     * @param tenantId 租户 ID
     * @param sourceActionId 来源动作
     * @return 承诺视图
     */
    BudgetDtos.CommitmentView release(Long tenantId, String sourceActionId);
}
