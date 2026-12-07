package com.omni.common.core.finance;

import java.time.LocalDate;
import java.util.List;

/** 库存期初受控导入的跨域契约。金额和数量使用十进制字符串。 */
public final class InventoryOpeningContracts {

    public static final int MAX_LINES = 200;

    private InventoryOpeningContracts() {
    }

    /** 旧账库存源行，数量使用已核定的 SKU 基本单位。 */
    public record Line(String sourceDocumentId, String sourceLineId, String skuCode, String baseUnit,
                       String quantity, String value, String batchNo, LocalDate expiryDate) {
    }

    /** Finance 在核对期初凭证和会计期后提交的库存期初命令。 */
    public record Command(String batchKey, Long financeVoucherId, String legalEntityCode, String currencyCode,
                          String warehouseCode, LocalDate openingDate, boolean replayOnly, List<Line> lines) {
    }

    /** Inventory 提交后返回的原批次及逐行库存流水。 */
    public record Receipt(Long id, String batchKey, Long financeVoucherId, String legalEntityCode, String currencyCode,
                          String warehouseCode, LocalDate openingDate, String totalQuantity, String totalValue,
                          List<ImportedLine> lines) {
    }

    /** 旧账源行与在新账中形成的不可变流水标识。 */
    public record ImportedLine(Long movementId, String sourceActionId, String sourceDocumentId, String sourceLineId,
                               String skuCode, Long skuId, String baseUnit, String quantity, String value, String batchNo,
                               LocalDate expiryDate) {
    }

    /** Master 对同一租户、法人和本批 SKU 的权威校验结果。 */
    public record MasterScope(Long tenantId, Long legalEntityId, String legalEntityCode, String baseCurrency,
                              List<Sku> skus) {
    }

    /** 已启用 SKU 的权威标识与基本单位。 */
    public record Sku(Long id, String code, String baseUnit) {
    }
}
