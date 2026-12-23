package com.omni.finance.service;

import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinCreditLimitRequest;
import com.omni.finance.entity.FinCreditNote;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinReceiptAllocation;

import java.util.List;

/**
 * 统一信控资金池引擎：预检、冻结、占用、红冲、核销释放与额度调整。
 *
 * @author Omni-Stack Team
 */
public interface CreditControlService {

    /** 新建资金池（按客商绑定的 creditPoolMode 自动路由池键）。 */
    CreditDtos.PoolView createPool(CreditDtos.PoolCreateRequest request);

    /** 查询资金池列表。 */
    List<CreditDtos.PoolView> listPools(Long partnerId, String legalEntityCode);

    /** 查询单个资金池。 */
    CreditDtos.PoolView getPool(Long poolId);

    /** 下单前信控预检（未建池返回 managed=false 以兼容存量）。 */
    CreditDtos.PrecheckResult precheck(CreditDtos.PrecheckCommand command);

    /** 预检并冻结订单净额（幂等键 sourceActionId）。 */
    CreditDtos.FreezeResult precheckAndFreeze(CreditDtos.FreezeCommand command);

    /** 冻结订单净额。 */
    CreditDtos.FreezeResult freeze(CreditDtos.FreezeCommand command);

    /** 解冻（支持部分/全额解冻）。 */
    CreditDtos.FreezeResult unfreeze(CreditDtos.FreezeCommand command);

    /** 预收充值。 */
    CreditDtos.PoolView recharge(CreditDtos.RechargeRequest request);

    /** 信控池冻结开关。 */
    CreditDtos.PoolView toggleFrozen(Long poolId, Integer frozenFlag);

    /** 开票时按 FIFO 消耗预收、不足占用授信额度。 */
    void occupyOnInvoice(Long tenantId, FinLedger ledger, FinArInvoice invoice, Long orderId);

    /** 贷项红冲时按原分摊比例精准冲正。 */
    void reverseOnCreditNote(Long tenantId, FinLedger ledger, FinCreditNote creditNote, FinArBalance balance);

    /** 收款核销时释放占用并按 Option A 返还已核销对应的预收缓冲。 */
    void releaseOnReceipt(Long tenantId, FinLedger ledger, FinReceipt receipt,
                          List<FinReceiptAllocation> allocations);

    /** 收款取消时按原 RECEIPT_RELEASE 流水精准回滚占用与预收缓冲。 */
    void rollbackOnReceiptCancel(Long tenantId, FinLedger ledger, FinReceipt receipt,
                                 List<FinReceiptAllocation> allocations);

    /** 额度调整审批通过后应用到资金池。 */
    void applyApprovedAdjustment(Long tenantId, FinCreditLimitRequest request);

    /** 在途冻结一键重算重置（按流水汇总重算冻结与占用）。 */
    CreditDtos.PoolView resetInTransit(Long poolId);

    /** 单法人池向共享池余额无损迁移。 */
    CreditDtos.PoolView migratePool(Long sourcePoolId, Long targetPoolId);

    /** 查询信控流水。 */
    List<CreditDtos.LedgerView> listLedgers(Long poolId);

    /** 清理到期临时额度并写入流水。 */
    int expireTempLimits();
}
