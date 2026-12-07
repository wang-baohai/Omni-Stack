package com.omni.procurement.service;

import com.omni.procurement.dto.PurchaseReturnRequests;
import com.omni.procurement.dto.PurchaseReturnViews;

import java.util.List;
import java.util.Map;

/**
 * 采购退货服务。
 *
 * @author Omni-Stack Team
 */
public interface PurchaseReturnService {

    /**
     * 创建采购退货并按来源键排入库存退回 Outbox。
     *
     * @param request 退货请求
     * @return 退货单
     */
    PurchaseReturnViews.ReturnVO create(PurchaseReturnRequests.CreateRequest request);

    /**
     * 查询指定采购订单的退货单。
     *
     * @param poId 采购订单 ID
     * @return 退货单列表
     */
    List<PurchaseReturnViews.ReturnVO> listByPo(Long poId);

    /** 按原退货请求和采购行读取一致的财务匹配事实。 */
    PurchaseReturnViews.ReturnMatchContext matchContext(String requestId);

    /**
     * 消费库存退回结果并幂等确认退货单。
     *
     * @param event 库存退回结果事件
     */
    void applyInventoryResult(Map<String, Object> event);
}
