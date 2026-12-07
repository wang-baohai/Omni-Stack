package com.omni.finance.service;

import com.omni.common.core.result.PageResult;
import com.omni.finance.dto.OpeningClosingDtos;

import java.util.List;

/**
 * 期初导入、关账与报表服务。
 *
 * @author Omni-Stack Team
 */
public interface OpeningClosingService {

    /**
     * 导入期初总账分录。
     *
     * @param tenantId 租户 ID
     * @param command 期初命令
     * @return 期初批次
     */
    OpeningClosingDtos.OpeningBatchView importOpening(
            Long tenantId, OpeningClosingDtos.OpeningCmd command);

    /**
     * 查询期初批次。
     *
     * @param tenantId 租户 ID
     * @return 批次列表
     */
    List<OpeningClosingDtos.OpeningBatchView> openings(Long tenantId);

    /** 从已过账的期初凭证核对并提交库存期初。 */
    OpeningClosingDtos.InventoryOpeningView importInventoryOpening(Long tenantId, OpeningClosingDtos.InventoryOpeningCmd command);

    /** 检查同批库存回执与总账库存期初控制额。 */
    OpeningClosingDtos.InventoryOpeningView inventoryOpening(Long tenantId, String batchKey);

    /**
     * 期间试算平衡。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间
     * @return 试算平衡
     */
    OpeningClosingDtos.TrialBalanceView trialBalance(Long tenantId, String periodCode);

    /**
     * 启动并完成期间关账（含损益结转）。
     *
     * @param tenantId 租户 ID
     * @param command 关账命令
     * @return 关账视图
     */
    OpeningClosingDtos.ClosingView close(Long tenantId, OpeningClosingDtos.ClosingCmd command);

    /**
     * 查询期间状态及与之相符的最近关账批次。
     *
     * @param tenantId 租户 ID
     * @param periodCode 会计期间
     * @return 期间状态和批次
     */
    OpeningClosingDtos.PeriodClosingView closingStatus(Long tenantId, String periodCode);

    /**
     * 财务报表。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间
     * @return 报表
     */
    OpeningClosingDtos.ReportView report(Long tenantId, String periodCode);

    /**
     * 按科目下钻期间凭证来源。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间
     * @param accountCode 科目编码
     * @return 下钻分录
     */
    OpeningClosingDtos.DrillView drill(Long tenantId, String periodCode, String accountCode);

    /**
     * 分页查询匹配报表口径的科目分录。
     *
     * @param tenantId 租户 ID
     * @param periodCode 会计期间
     * @param accountCode 科目编码
     * @param statement 报表口径
     * @param page 页码
     * @param size 每页记录数
     * @return 业务来源与凭证分录
     */
    PageResult<OpeningClosingDtos.DrillLine> statementEntries(Long tenantId, String periodCode, String accountCode,
                                                             OpeningClosingDtos.Statement statement, int page, int size);

    /**
     * 期间控制对账。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间
     * @return 对账结果
     */
    OpeningClosingDtos.ReconciliationView reconciliation(Long tenantId, String periodCode);
}
