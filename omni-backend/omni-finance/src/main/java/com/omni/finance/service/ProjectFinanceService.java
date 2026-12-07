package com.omni.finance.service;

import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.ProjectFinanceDtos;

import java.util.List;

/**
 * 项目费控与盈利服务。
 *
 * @author Omni-Stack Team
 */
public interface ProjectFinanceService {

    /** 创建费用申请并启动审批。 */
    ProjectFinanceDtos.ExpenseView createExpense(ProjectFinanceDtos.ExpenseRequest request);

    /** 查询项目费用。 */
    List<ProjectFinanceDtos.ExpenseView> expenses(Long projectId);

    /** 创建借支并启动审批。 */
    ProjectFinanceDtos.AdvanceView createAdvance(ProjectFinanceDtos.AdvanceRequest request);

    /** 查询项目借支。 */
    List<ProjectFinanceDtos.AdvanceView> advances(Long projectId);

    /** 借支支付（Q-12 门）。 */
    ProjectFinanceDtos.AdvanceView payAdvance(
            Long id, ProjectFinanceDtos.AdvancePayRequest request);

    /** 创建报销并启动审批。 */
    ProjectFinanceDtos.ReimbursementView createReimbursement(
            ProjectFinanceDtos.ReimbursementRequest request);

    /** 查询项目报销。 */
    List<ProjectFinanceDtos.ReimbursementView> reimbursements(Long projectId);

    /** 登记项目收入（受控）。 */
    void registerRevenue(ProjectFinanceDtos.RevenueRequest request);

    /** 处理审批完成事件。 */
    void handleCompletion(WorkflowStartClient.ProcessCompletedEvent event);

    /** 项目盈利（C-18）。 */
    ProjectFinanceDtos.ProfitView profit(Long tenantId, Long projectId, String period);

    /** 以已签名的委托查询项目盈利，沿用用户实际权限和项目范围。 */
    ProjectFinanceDtos.ProfitView delegatedProfit(Long tenantId, Long projectId, String period, String delegation);
}
