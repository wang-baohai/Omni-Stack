package com.omni.sales.service;

import com.omni.common.core.finance.TaxConfigurationContracts;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.sales.dto.SalesInternalDtos;
import com.omni.sales.dto.SalesDtos;

import java.util.List;

/**
 * 销售报价与订单服务。
 *
 * @author Omni-Stack Team
 */
public interface SalesOrderService {
    /** 根据批准的切换清单创建本域的销售待交付订单。 */
    OrderOpeningDtos.Receipt importOpeningOrders(OrderOpeningDtos.Batch batch);

    /** 查询本租户原批次的销售导入回执。 */
    OrderOpeningDtos.Receipt openingReceipt(String batchKey);

    /** 查询当前试点报价的可选税务配置。 */
    List<TaxConfigurationContracts.Version> availableTaxConfigurations(Long tenantId, String currency);

    /** 查询指定法人及币种下报价可选的已批准税务配置。 */
    default List<TaxConfigurationContracts.Version> availableTaxConfigurations(
            Long tenantId, String currency, String legalEntityCode) {
        return availableTaxConfigurations(tenantId, currency);
    }

    /**
     * 创建报价草稿。
     *
     * @param tenantId 租户 ID
     * @param request 创建请求
     * @return 报价视图
     */
    SalesDtos.QuoteView createQuote(Long tenantId, SalesDtos.CreateQuoteRequest request);

    /**
     * 确认报价并生成销售订单。
     *
     * @param tenantId 租户 ID
     * @param quoteId 报价 ID
     * @param request 确认请求
     * @return 订单视图
     */
    SalesDtos.OrderView confirmQuote(Long tenantId, Long quoteId, SalesDtos.ConfirmRequest request);

    /**
     * 分页查询报价。
     *
     * @param tenantId 租户 ID
     * @param query 查询条件
     * @return 报价分页
     */
    PageResult<SalesDtos.QuoteView> quotePage(Long tenantId, SalesDtos.Query query);

    /**
     * 查询报价详情。
     *
     * @param tenantId 租户 ID
     * @param id 报价 ID
     * @return 报价视图
     */
    SalesDtos.QuoteView quoteGet(Long tenantId, Long id);

    /**
     * 分页查询订单。
     *
     * @param tenantId 租户 ID
     * @param query 查询条件
     * @return 订单分页
     */
    PageResult<SalesDtos.OrderView> orderPage(Long tenantId, SalesDtos.Query query);

    /**
     * 查询订单详情。
     *
     * @param tenantId 租户 ID
     * @param id 订单 ID
     * @return 订单视图
     */
    SalesDtos.OrderView orderGet(Long tenantId, Long id);

    /**
     * 统计伙伴在途销售引用数量（草稿报价 + 未关闭/未取消订单）。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID
     * @return 在途引用数量
     */
    long activeReferenceCountByPartner(Long tenantId, Long partnerId);

    /**
     * 汇总已确认订单扣除销退后的未开票净额（供财务信控对账巡检使用）。
     *
     * @param tenantId        租户 ID
     * @param legalEntityCode 我方法人编码
     * @param partnerId       伙伴 ID
     * @param currencyCode    币种
     * @return 未开票净额汇总
     */
    SalesInternalDtos.OpenUnbilledSummary openUnbilledSummary(
            Long tenantId, String legalEntityCode, Long partnerId, String currencyCode);
}
