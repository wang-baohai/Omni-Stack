package com.omni.sales.service;

import com.omni.sales.dto.FulfillmentDtos;

import java.util.List;

/**
 * 销售履约服务。
 *
 * @author Omni-Stack Team
 */
public interface FulfillmentService {

    /**
     * 预留库存。
     *
     * @param tenantId 租户 ID
     * @param orderId 订单 ID
     * @param command 预留命令
     * @return 履约视图
     */
    FulfillmentDtos.FulfillmentView reserve(Long tenantId, Long orderId,
                                            FulfillmentDtos.ReserveCmd command);

    /**
     * 出库交付。
     *
     * @param tenantId 租户 ID
     * @param orderId 订单 ID
     * @param command 出库命令
     * @return 履约视图
     */
    FulfillmentDtos.FulfillmentView deliver(Long tenantId, Long orderId,
                                            FulfillmentDtos.DeliverCmd command);

    /**
     * 客户销退。
     *
     * @param tenantId 租户 ID
     * @param orderId 订单 ID
     * @param command 销退命令
     * @return 履约视图
     */
    FulfillmentDtos.FulfillmentView returnGoods(Long tenantId, Long orderId,
                                                FulfillmentDtos.ReturnCmd command);

    /**
     * 释放预留。
     *
     * @param tenantId 租户 ID
     * @param actionId 预留动作 ID
     * @return 履约视图
     */
    FulfillmentDtos.FulfillmentView release(Long tenantId, String actionId);

    /**
     * 查询订单履约动作。
     *
     * @param tenantId 租户 ID
     * @param orderId 订单 ID
     * @return 履约列表
     */
    List<FulfillmentDtos.FulfillmentView> list(Long tenantId, Long orderId);

    /** 按项目查询一页已确认出库及销退的源动作。 */
    List<FulfillmentDtos.FulfillmentView> projectMovements(Long tenantId, Long projectId, Long afterId);
}
