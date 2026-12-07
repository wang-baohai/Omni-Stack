package com.omni.finance.service;

import com.omni.finance.dto.MultiLedgerDtos;
import com.omni.finance.dto.OpeningClosingDtos;

import java.util.List;

/**
 * 多法人账簿、外币核算与内部往来服务。
 *
 * @author Omni-Stack Team
 */
public interface MultiLedgerService {

    /**
     * 查询可用账簿。
     *
     * @param tenantId 租户 ID
     * @return 账簿列表
     */
    List<MultiLedgerDtos.BookView> books(Long tenantId);

    /**
     * 保存汇率快照。
     *
     * @param tenantId 租户 ID
     * @param command 汇率命令
     * @return 汇率视图
     */
    MultiLedgerDtos.RateView saveRate(Long tenantId, MultiLedgerDtos.RateCmd command);

    /**
     * 查询指定账簿汇率快照。
     *
     * @param tenantId 租户 ID
     * @param ledgerCode 账簿编码
     * @return 汇率列表
     */
    List<MultiLedgerDtos.RateView> rates(Long tenantId, String ledgerCode);

    /**
     * 向指定账簿导入期初。
     *
     * @param tenantId 租户 ID
     * @param command 期初命令
     * @return 账簿状态
     */
    MultiLedgerDtos.BookView openBook(Long tenantId, MultiLedgerDtos.BookOpeningCmd command);

    /**
     * 指定账簿期间试算。
     *
     * @param tenantId 租户 ID
     * @param ledgerCode 账簿编码
     * @param periodCode 期间
     * @return 试算平衡
     */
    OpeningClosingDtos.TrialBalanceView trial(Long tenantId, String ledgerCode, String periodCode);

    /**
     * 外币应收账单。
     *
     * @param tenantId 租户 ID
     * @param command 账单命令
     * @return 账单视图
     */
    MultiLedgerDtos.FxInvoiceView createFxInvoice(
            Long tenantId, MultiLedgerDtos.FxInvoiceCmd command);

    /**
     * 外币收款并确认汇兑差。
     *
     * @param tenantId 租户 ID
     * @param command 收款命令
     * @return 收款视图
     */
    MultiLedgerDtos.FxReceiptView receiveFx(
            Long tenantId, MultiLedgerDtos.FxReceiptCmd command);

    /**
     * 两个法人账簿的双边内部往来过账。
     *
     * @param tenantId 租户 ID
     * @param command 内部往来命令
     * @return 配对视图
     */
    MultiLedgerDtos.IntercompanyView postIntercompany(
            Long tenantId, MultiLedgerDtos.IntercompanyCmd command);

    /**
     * 查询内部往来配对。
     *
     * @param tenantId 租户 ID
     * @return 配对列表
     */
    List<MultiLedgerDtos.IntercompanyView> intercompany(Long tenantId);

    /**
     * 指定账簿现金流量表。
     *
     * @param tenantId 租户 ID
     * @param ledgerCode 账簿编码
     * @param periodCode 期间
     * @return 现金流量表
     */
    MultiLedgerDtos.CashFlowView cashFlow(Long tenantId, String ledgerCode, String periodCode);
}
