package com.omni.inventory.service;

import com.omni.inventory.dto.InventoryWarehouseDtos;

import java.util.List;

/**
 * 多仓调拨、批次追溯与补货服务。
 *
 * @author Omni-Stack Team
 */
public interface InventoryWarehouseService {

    /**
     * 发出在途调拨。
     *
     * @param tenantId 租户 ID
     * @param request 调拨请求
     * @return 调拨视图
     */
    InventoryWarehouseDtos.TransferView ship(
            Long tenantId, InventoryWarehouseDtos.TransferShipRequest request);

    /**
     * 接收在途调拨。
     *
     * @param tenantId 租户 ID
     * @param transferId 调拨 ID
     * @return 调拨视图
     */
    InventoryWarehouseDtos.TransferView receive(Long tenantId, Long transferId);

    /**
     * 批次入库。
     *
     * @param tenantId 租户 ID
     * @param request 入库请求
     * @return 批次视图
     */
    InventoryWarehouseDtos.BatchView receiveBatch(
            Long tenantId, InventoryWarehouseDtos.BatchReceiveRequest request);

    /**
     * 释放隔离批次到可用量。
     *
     * @param tenantId 租户 ID
     * @param batchId 批次 ID
     * @return 批次视图
     */
    InventoryWarehouseDtos.BatchView releaseBatch(Long tenantId, Long batchId);

    /**
     * 查询批次。
     *
     * @param tenantId 租户 ID
     * @param warehouseCode 仓库编码
     * @param skuCode SKU 编码
     * @return 批次列表
     */
    List<InventoryWarehouseDtos.BatchView> batches(
            Long tenantId, String warehouseCode, String skuCode);

    /**
     * 保存补货策略。
     *
     * @param tenantId 租户 ID
     * @param request 策略请求
     * @return 补货建议
     */
    InventoryWarehouseDtos.ReplenishmentLine savePolicy(
            Long tenantId, InventoryWarehouseDtos.PolicyRequest request);

    /**
     * 计算补货建议。
     *
     * @param tenantId 租户 ID
     * @param warehouseCode 仓库编码
     * @return 建议集合
     */
    InventoryWarehouseDtos.ReplenishmentView replenishment(
            Long tenantId, String warehouseCode);
}
