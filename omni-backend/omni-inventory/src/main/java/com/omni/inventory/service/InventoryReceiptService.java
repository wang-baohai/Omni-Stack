package com.omni.inventory.service;

import com.omni.inventory.dto.InventoryViews;

import java.util.Map;

/**
 * 仓储收货与库存余额服务。
 *
 * @author Omni-Stack Team
 */
public interface InventoryReceiptService {

    /** 仓储事件收件结果。 */
    enum ReceiptResult {
        PROCESSED, WAITING_RECEIPT, FAILED, IGNORED
    }

    /**
     * 处理 Procurement 仓储收货事件。
     *
     * @param event 事件信封
     * @return 本次提交后的收件结果
     */
    ReceiptResult applyEvent(Map<String, Object> event);

    /**
     * 在指定租户内接续到期的质检落库。
     *
     * @param tenantId 收件租户
     * @param inboxId 原收件 ID
     * @return 实际接续结果
     */
    ReceiptResult retryQualityReceipt(Long tenantId, Long inboxId);

    /**
     * 查询收货行仓储状态。
     *
     * @param tenantId           租户 ID
     * @param goodsReceiptLineId 收货行 ID
     * @return 仓储状态
     */
    InventoryViews.ReceiptStatusVO receiptStatus(Long tenantId, Long goodsReceiptLineId);

    /**
     * 查询库存余额。
     *
     * @param tenantId      租户 ID
     * @param warehouseCode 仓库编码
     * @param skuCode       SKU 编码
     * @return 余额
     */
    InventoryViews.BalanceVO balance(Long tenantId, String warehouseCode, String skuCode);
}
