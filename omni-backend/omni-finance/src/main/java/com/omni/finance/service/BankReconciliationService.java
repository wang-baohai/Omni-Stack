package com.omni.finance.service;

import com.omni.finance.dto.BankDtos;
import com.omni.finance.entity.FinBankLine;
import com.omni.finance.entity.FinLedger;

import java.util.List;

/**
 * 银行回单导入与匹配服务。
 *
 * @author Omni-Stack Team
 */
public interface BankReconciliationService {

    /** 查询当前用户可见的试点结算账户。 */
    BankDtos.AccountView account(Long tenantId);

    /** 按批准依据设定试点结算账户。 */
    BankDtos.AccountView bindAccount(Long tenantId, BankDtos.AccountCmd command);

    /** 查询当前回单行可匹配的已确认现金动作。 */
    List<BankDtos.CashCandidate> candidates(Long tenantId, Long lineId);

    /** 留存批准依据并处置冲突文件。 */
    BankDtos.BatchView discardDifference(Long tenantId, Long batchId, BankDtos.ResolveCmd command);

    /**
     * 导入银行回单 CSV。
     *
     * @param tenantId 租户 ID
     * @param command 导入命令
     * @return 批次视图
     */
    BankDtos.BatchView importCsv(Long tenantId, BankDtos.ImportCmd command);

    /**
     * 匹配回单行与已确认现金动作。
     *
     * @param tenantId 租户 ID
     * @param lineId 回单行 ID
     * @param command 匹配命令
     * @return 回单行视图
     */
    BankDtos.LineView match(Long tenantId, Long lineId, BankDtos.MatchCmd command);

    /** 在贷项结算事务内锁定绑定银行账户的未登记入账回单。 */
    FinBankLine lockSupplierRefundLine(FinLedger ledger, Long lineId);

    /** 贷项退款和凭证均已入账，在同一事务内关联银行回单。 */
    void matchSupplierRefund(FinBankLine line, Long settlementId, String actionId);

    /**
     * 撤销匹配。
     *
     * @param tenantId 租户 ID
     * @param lineId 回单行 ID
     * @return 回单行视图
     */
    BankDtos.LineView unmatch(Long tenantId, Long lineId);

    /**
     * 查询回单批次及行。
     *
     * @param tenantId 租户 ID
     * @return 批次列表
     */
    List<BankDtos.BatchView> batches(Long tenantId);

    /**
     * 查询回单行。
     *
     * @param tenantId 租户 ID
     * @param status 状态，可空
     * @return 回单行
     */
    List<BankDtos.LineView> lines(Long tenantId, String status);

    /**
     * 关账阻塞统计。
     *
     * @param tenantId 租户 ID
     * @param periodCode 期间，可空
     * @return 未匹配与差异数量
     */
    BankDtos.CloseBlockerView closeBlockers(Long tenantId, String periodCode);
}
