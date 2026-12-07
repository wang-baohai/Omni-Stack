package com.omni.finance.service;

import com.omni.common.core.result.PageResult;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinVoucher;

import java.util.List;

/**
 * 总账过账与查询服务。
 *
 * @author Omni-Stack Team
 */
public interface LedgerPostingService {

    /** 盘点第一阶段的凭证类型。 */
    String STOCKTAKE_PENDING = "STOCKTAKE_PENDING";
    /** 可独立启用的盘点第一阶段过账规则。 */
    String STOCKTAKE_RULE = "STOCKTAKE-PENDING-v1";
    /** 仅允许盘点审批子账生成的重分类凭证与规则。 */
    String STOCKTAKE_RESOLUTION = "STOCKTAKE_RESOLUTION";
    String STOCKTAKE_RESOLUTION_RULE = "STOCKTAKE-RESOLUTION-v1";
    /** 仅由受控工序成本入口生成的凭证。 */
    String MANUFACTURING_OPERATION = "PROD_OPERATION_COST";
    /** 制造工序的专用过账规则。 */
    String MANUFACTURING_OPERATION_RULE = "MFG-OPERATION-COST-v1";
    /** 专用工资实际付款凭证及适用规则。 */
    String PAYROLL_PAYMENT = "PAYROLL_PAYMENT";
    String PAYROLL_PAYMENT_RULE = "PAYROLL-PAYMENT-v2";
    /** 票据核对与应收应付子账共同入账的来源域。 */
    String TAX_RECEIPT = "TAX_RECEIPT";
    /** 归一化采购正向票据凭证。 */
    String TAX_PURCHASE_INVOICE = "TAX_PURCHASE_INVOICE";
    /** 归一化销售正向票据凭证。 */
    String TAX_SALES_INVOICE = "TAX_SALES_INVOICE";
    /** 外部票据应收应付专用会计规则。 */
    String TAX_INVOICE_RULE = "TAX-INVOICE-POSTING";
    /** 供应商贷项待收的退款与抵扣来源。 */
    String SUPPLIER_CREDIT_SETTLEMENT = "SUPPLIER_CREDIT_SETTLEMENT";
    String SUPPLIER_REFUND = "SUPPLIER_REFUND";
    String SUPPLIER_OFFSET = "SUPPLIER_OFFSET";

    /**
     * 在开放期间内幂等过账一份平衡凭证。
     *
     * @param tenantId 租户 ID
     * @param request 过账请求
     * @return 凭证
     */
    LedgerDtos.VoucherView post(Long tenantId, LedgerDtos.PostingRequest request);

    /** 在正式期初批次的本地事务中生成原总账期初凭证。 */
    LedgerDtos.VoucherView postOpening(Long tenantId, LedgerDtos.PostingRequest request);

    /** 由盘点子账事务按核实的专用规则版本写入首证。 */
    LedgerDtos.VoucherView postStocktakePending(Long tenantId, LedgerDtos.PostingRequest request, int versionNo);

    /** 在已授权的盘点处置事务中生成重分类凭证。 */
    LedgerDtos.VoucherView postStocktakeResolution(Long tenantId, LedgerDtos.PostingRequest request, int versionNo);

    /** 使用已核实的工序成本规则，在本地期间锁下生成凭证。 */
    LedgerDtos.VoucherView postManufacturingOperation(Long tenantId, LedgerDtos.PostingRequest request, int versionNo);

    /** 在已核实工资批次、审批及实际出款的本地事务内生成现金凭证。 */
    LedgerDtos.VoucherView postPayrollPayment(Long tenantId, LedgerDtos.PostingRequest request);

    /** 在已锁定票据及子账入账的本地事务内按批准版本生成一张凭证。 */
    LedgerDtos.VoucherView postTaxInvoice(Long tenantId, LedgerDtos.PostingRequest request, int versionNo);

    /** 由已核对原库存退货和红字的子账事务生成 C-14 唯一凭证。 */
    LedgerDtos.VoucherView postPurchaseReturnCredit(Long tenantId, LedgerDtos.PostingRequest request, int versionNo);

    /** 与已核对结算、应付或银行回单在同一事务内写入核销凭证。 */
    LedgerDtos.VoucherView postSupplierCreditSettlement(Long tenantId, LedgerDtos.PostingRequest request);

    /**
     * 在持有期间控制权的关账事务内写入损益结转凭证。
     *
     * @param tenantId 租户
     * @param closingBatchId 持有本期间的关账批次
     * @param request 关账过账请求
     * @return 已过账的关账凭证
     */
    LedgerDtos.VoucherView postPeriodClose(Long tenantId, Long closingBatchId, LedgerDtos.PostingRequest request);

    /**
     * 对已过账凭证生成受控反向凭证。
     *
     * @param tenantId 租户 ID
     * @param voucherId 原凭证 ID
     * @param request 冲销请求
     * @return 反向凭证
     */
    LedgerDtos.VoucherView reverse(Long tenantId, Long voucherId, LedgerDtos.ReverseRequest request);

    /**
     * 分页查询凭证。
     *
     * @param tenantId 租户 ID
     * @param query 查询条件
     * @return 凭证分页
     */
    PageResult<LedgerDtos.VoucherView> page(Long tenantId, LedgerDtos.VoucherQuery query);

    /**
     * 查询凭证详情。
     *
     * @param tenantId 租户 ID
     * @param id 凭证 ID
     * @return 凭证详情
     */
    LedgerDtos.VoucherView get(Long tenantId, Long id);

    /**
     * 按来源键查询有效凭证。
     *
     * @param tenantId 租户 ID
     * @param query 来源查询
     * @return 凭证或 null
     */
    FinVoucher findBySource(Long tenantId, LedgerDtos.SourceQuery query);

    /**
     * 查询过账异常。
     *
     * @param tenantId 租户 ID
     * @param status 状态，可空
     * @return 异常列表
     */
    List<LedgerDtos.ExceptionView> exceptions(Long tenantId, String status);

    /**
     * 按异常记录重放一次过账。
     *
     * @param tenantId 租户 ID
     * @param exceptionId 异常 ID
     * @return 重放后的凭证
     */
    LedgerDtos.VoucherView retryException(Long tenantId, Long exceptionId);
}
