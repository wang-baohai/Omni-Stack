package com.omni.finance.service;

import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinCreditReconciliationLog;

import java.util.List;

/**
 * 信控定时对账巡检服务。
 *
 * @author Omni-Stack Team
 */
public interface CreditReconciliationService {

    /**
     * 跨租户遍历全部启用资金池执行对账并落盘巡检日志（仅供 XXL-JOB 调度调用）。
     *
     * @return 巡检日志列表
     */
    List<FinCreditReconciliationLog> reconcileAll();

    /**
     * 仅对当前租户（且在当前用户数据权限范围内）的启用资金池执行对账（供 HTTP 手工触发）。
     *
     * @return 巡检日志视图列表（金额为十进制字符串，不含 tenantId）
     */
    List<CreditDtos.ReconciliationLogView> reconcileCurrentTenant();

    /**
     * 查询当前租户最近的信控对账巡检日志（受数据权限约束）。
     *
     * @param poolId 可选资金池 ID
     * @return 巡检日志视图列表
     */
    List<CreditDtos.ReconciliationLogView> listLogs(Long poolId);
}
