package com.omni.finance.service;

import com.omni.common.core.result.PageResult;
import com.omni.finance.dto.PaymentDtos;

import java.util.List;

/**
 * 供应商付款与核销服务。
 *
 * @author Omni-Stack Team
 */
public interface SupplierPaymentService {

    /**
     * 创建付款申请。
     *
     * @param tenantId 租户 ID
     * @param request 创建请求
     * @return 付款视图
     */
    PaymentDtos.PaymentView create(Long tenantId, PaymentDtos.CreateRequest request);

    /**
     * 提交或续接供应商付款审批。
     *
     * @param tenantId 租户 ID
     * @param paymentId 付款 ID
     * @param request 审批提交请求
     * @return 付款视图
     */
    PaymentDtos.PaymentView submit(Long tenantId, Long paymentId, PaymentDtos.SubmitRequest request);

    /**
     * 确认付款并生成银行出账与凭证。
     *
     * @param tenantId 租户 ID
     * @param paymentId 付款 ID
     * @param request 确认请求
     * @return 付款视图
     */
    PaymentDtos.PaymentView confirm(Long tenantId, Long paymentId,
                                    PaymentDtos.ConfirmRequest request);

    /**
     * 分页查询付款。
     *
     * @param tenantId 租户 ID
     * @param query 查询条件
     * @return 付款分页
     */
    PageResult<PaymentDtos.PaymentView> page(Long tenantId, PaymentDtos.Query query);

    /**
     * 查询付款详情。
     *
     * @param tenantId 租户 ID
     * @param id 付款 ID
     * @return 付款视图
     */
    PaymentDtos.PaymentView get(Long tenantId, Long id);

    /**
     * 查询银行出账。
     *
     * @param tenantId 租户 ID
     * @return 出账列表
     */
    List<PaymentDtos.OutflowView> outflows(Long tenantId);
}
