package com.omni.inventory.service;

import com.omni.inventory.dto.InventoryViews;

import java.time.LocalDate;

/**
 * 库存估值（C-11）。
 *
 * @author Omni-Stack Team
 */
public interface InventoryValuationService {

    /**
     * 按仓库/日期读取库存数量与价值。
     *
     * @param tenantId 租户 ID
     * @param warehouseCode 仓库编码
     * @param asOfDate 截止日期，可空（默认当前）
     * @return 估值视图
     */
    InventoryViews.ValuationVO valuation(Long tenantId, String warehouseCode, LocalDate asOfDate);
}
