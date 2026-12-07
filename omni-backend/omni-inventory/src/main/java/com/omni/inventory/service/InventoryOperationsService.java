package com.omni.inventory.service;

import com.omni.common.core.result.PageResult;
import com.omni.inventory.dto.InventoryOperationViews;
import com.omni.inventory.dto.InventoryRequests;
import com.omni.inventory.dto.InventoryViews;

import java.util.List;

/**
 * 库存预留、出库、盘点与调拨服务。
 *
 * @author Omni-Stack Team
 */
public interface InventoryOperationsService {

    /** 创建预留。 */
    InventoryOperationViews.ReservationVO reserve(Long tenantId, InventoryRequests.ReserveRequest request);

    /** 释放预留。 */
    InventoryOperationViews.ReservationVO releaseReservation(Long tenantId, Long id);

    /** 出库并结转成本。 */
    InventoryOperationViews.IssueVO issue(Long tenantId, InventoryRequests.IssueRequest request);

    /**
     * 客户销退入库，引用原出库成本并校验可退上限。
     *
     * @param tenantId 租户 ID
     * @param request 销退请求
     * @return 销退视图
     */
    InventoryOperationViews.ReturnVO customerReturn(
            Long tenantId, InventoryRequests.CustomerReturnRequest request);

    /**
     * 生产领料出库（C-15），支持指定批次或默认 FIFO。
     *
     * @param tenantId 租户 ID
     * @param request 领料请求
     * @return 出库视图
     */
    InventoryOperationViews.IssueVO productionIssue(
            Long tenantId, InventoryRequests.ProductionIssueRequest request);

    /**
     * 生产退料入库（C-15），引用原领料成本并校验可退上限。
     *
     * @param tenantId 租户 ID
     * @param request 退料请求
     * @return 退料视图
     */
    InventoryOperationViews.ReturnVO productionReturn(
            Long tenantId, InventoryRequests.ProductionReturnRequest request);

    /**
     * 成品入库（C-16），按批准单位成本入账并登记批次。
     *
     * @param tenantId 租户 ID
     * @param request 成品入库请求
     * @return 入库视图
     */
    InventoryOperationViews.ProductionReceiptVO productionReceipt(
            Long tenantId, InventoryRequests.ProductionReceiptRequest request);

    /** 盘点差异调整。 */
    InventoryOperationViews.StocktakeVO stocktake(Long tenantId, InventoryRequests.StocktakeRequest request);

    /** 按本租户仓库分页查询已登记盘点。 */
    PageResult<InventoryOperationViews.StocktakeVO> stocktakes(
            Long tenantId, String warehouseCode, String skuCode, int page, int size);

    /** 内部调拨。 */
    InventoryOperationViews.TransferVO transfer(Long tenantId, InventoryRequests.TransferRequest request);

    /** 查询移动历史。 */
    List<InventoryViews.MovementVO> movements(Long tenantId, String warehouseCode, String skuCode);
}
