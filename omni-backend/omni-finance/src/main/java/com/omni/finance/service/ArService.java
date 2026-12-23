package com.omni.finance.service;

import com.omni.finance.dto.ArDtos;
import com.omni.finance.dto.PartnerFinanceDtos;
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
     * 取消已确认收款，回滚应收核销、信控占用释放并冲销原总账凭证。
     *
     * @param tenantId  租户 ID
     * @param receiptId 收款 ID
     * @param command   取消命令
     * @return 收款视图
     */
    ArDtos.ReceiptView cancelReceipt(Long tenantId, Long receiptId, ArDtos.CancelReceiptCmd command);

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

    /**
     * 查询收款记录列表。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID，可空
     * @return 收款视图列表
     */
    List<ArDtos.ReceiptView> listReceipts(Long tenantId, Long partnerId);

    /**
     * 统计伙伴未清应收数量（status = OPEN）。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID
     * @return 未清应收数量
     */
    long openBalanceCountByPartner(Long tenantId, Long partnerId);

    /**
     * 汇总某伙伴在指定法人的逾期未清应收并判断是否触发下单拦截。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @return 逾期摘要
     */
    PartnerFinanceDtos.OverdueSummaryVO overdueSummary(Long tenantId, String legalEntityCode, Long partnerId);
}
