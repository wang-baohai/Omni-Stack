package com.omni.finance.service;

import com.omni.finance.dto.ArDtos;
import com.omni.finance.entity.FinLedger;

import java.util.List;

/**
 * 应收、回款与贷项服务。
 *
 * @author Omni-Stack Team
 */
public interface ArService {

    /**
     * 以生效交付为来源确认应收账单。
     *
     * @param tenantId 租户 ID
     * @param command 命令
     * @return 账单视图
     */
    ArDtos.InvoiceView createInvoice(Long tenantId, ArDtos.CreateInvoiceCmd command);

    /** 在外部票据事务中按有效履约登记含税应收。 */
    void recordTaxInvoice(FinLedger ledger, TaxInvoiceAllocation allocation);

    /**
     * 确认收款并核销未清应收。
     *
     * @param tenantId 租户 ID
     * @param command 命令
     * @return 收款视图
     */
    ArDtos.ReceiptView receive(Long tenantId, ArDtos.ReceiveCmd command);

    /**
     * 贷项冲减应收。
     *
     * @param tenantId 租户 ID
     * @param command 命令
     * @return 受影响未清应收
     */
    ArDtos.BalanceView creditNote(Long tenantId, ArDtos.CreditCmd command);

    /**
     * 查询伙伴未清应收。
     *
     * @param tenantId 租户 ID
     * @param partnerId 伙伴 ID，可空
     * @return 未清应收
     */
    List<ArDtos.BalanceView> balances(Long tenantId, Long partnerId);
}
