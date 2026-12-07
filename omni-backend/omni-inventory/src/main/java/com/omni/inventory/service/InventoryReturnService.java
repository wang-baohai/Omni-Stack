package com.omni.inventory.service;

import java.util.Map;

/**
 * 采购退货入库服务。
 *
 * @author Omni-Stack Team
 */
public interface InventoryReturnService {

    /**
     * 消费采购退货请求，扣减可用库存并按原收货成本生成 RETURN_OUT 流水。
     *
     * @param event 采购退货事件
     */
    void applyEvent(Map<String, Object> event);
}
