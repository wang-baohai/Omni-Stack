package com.omni.finance.service;

import com.omni.common.core.result.PageResult;
import com.omni.finance.dto.InvoiceDtos;
import com.omni.finance.entity.FinLedger;

import java.util.List;

/**
 * 供应商账单匹配与未清应付服务。
 *
 * @author Omni-Stack Team
 */
public interface SupplierInvoiceService {

    /**
     * 创建并匹配供应商账单。
     *
     * @param tenantId 租户 ID
     * @param request 创建请求
     * @return 账单视图
     */
    InvoiceDtos.InvoiceView create(Long tenantId, InvoiceDtos.CreateRequest request);

    /** 在外部票据事务中匹配一个来源订单并登记含税应付。 */
    void recordTaxInvoice(FinLedger ledger, TaxInvoiceAllocation allocation);

    /**
     * 保存待入账账单的更正并重新核对采购、收货和账单。
     *
     * @param tenantId 租户 ID
     * @param invoiceId 原账单 ID
     * @param operatorUserId 认证操作人
     * @param request 更正命令
     * @return 原账单的新匹配结果
     */
    InvoiceDtos.InvoiceView rematch(Long tenantId, Long invoiceId, Long operatorUserId, InvoiceDtos.RematchRequest request);

    /**
     * 分页查询账单。
     *
     * @param tenantId 租户 ID
     * @param query 查询条件
     * @return 账单分页
     */
    PageResult<InvoiceDtos.InvoiceView> page(Long tenantId, InvoiceDtos.Query query);

    /**
     * 查询账单详情。
     *
     * @param tenantId 租户 ID
     * @param id 账单 ID
     * @return 账单视图
     */
    InvoiceDtos.InvoiceView get(Long tenantId, Long id);

    /**
     * 查询账单差异。
     *
     * @param tenantId 租户 ID
     * @return 差异列表
     */
    List<InvoiceDtos.ExceptionView> exceptions(Long tenantId);

    /**
     * 查询未清应付。
     *
     * @param tenantId 租户 ID
     * @param supplierId 供应商 ID，可空
     * @return 未清应付
     */
    List<InvoiceDtos.ApView> apBalances(Long tenantId, Long supplierId);
}
