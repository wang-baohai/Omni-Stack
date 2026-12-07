package com.omni.inventory.service;

import com.omni.common.core.finance.InventoryOpeningContracts;

/** 库存期初导入与原批次恢复。 */
public interface InventoryOpeningService {

    /** 以事务一次写入库存期初余额、流水和批次。 */
    InventoryOpeningContracts.Receipt importOpening(Long tenantId, InventoryOpeningContracts.Command command);

    /** 按原批次键读取已提交回执，尚未导入时返回空。 */
    InventoryOpeningContracts.Receipt receipt(Long tenantId, String batchKey);
}
