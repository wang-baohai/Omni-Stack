package com.omni.inventory.service;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.inventory.client.MasterInventoryIdentityClient;
import com.omni.inventory.dto.InventoryStockMovementEvent;
import com.omni.inventory.entity.InvStockMovement;
import com.omni.inventory.entity.InvStocktake;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * C-04 库存移动事件发布器。
 * <p>仅在移动与余额同一事务提交后由 Outbox 中继投递，财务按来源键幂等过账。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryStockMovementPublisher {

    private static final String BINDING = "inventory-stock-movement-out-0";
    private static final String EVENT_TYPE = "inventory.stock-movement.confirmed.v1";
    private static final String PROCUREMENT = "PROCUREMENT";
    private static final String STOCKTAKE_CONTRACT = "C-04-STOCKTAKE-v1";
    private static final int MAX_MESSAGE_KEY_LENGTH = 128;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> POSTING_TYPES =
            Set.of("RECEIPT_PENDING", "RECEIPT_AVAILABLE", "ISSUE", "RETURN_IN",
                    "PROD_ISSUE", "PROD_RETURN", "FG_RECEIPT");

    private final ReliableMessageRelay reliableMessageRelay;
    private final MasterInventoryIdentityClient masterIdentityClient;

    /**
     * 在流水写入前记录经过核对的仓库、法人和 SKU。采购价值的币种沿用该动作的来源。
     *
     * @param movement 即将写入的库存移动
     * @param warehouseCode 库存领域已解析的仓库编码
     */
    public void preparePostingIdentity(InvStockMovement movement, String warehouseCode) {
        if (eventMovementType(movement) == null) {
            return;
        }
        prepareIdentity(movement, warehouseCode);
    }

    /** 新盘点沿用 Master 核实的库存法人、SKU 和本位币。 */
    public void prepareStocktakeIdentity(InvStockMovement movement, String warehouseCode) {
        prepareIdentity(movement, warehouseCode);
        if (movement.getLegalEntityId() == null || movement.getSkuId() == null
                || movement.getCurrencyCode() == null) {
            throw new BusinessException(409, "盘点调整缺少可核对的主数据或币种");
        }
    }

    private void prepareIdentity(InvStockMovement movement, String warehouseCode) {
        movement.setWarehouseCode(warehouseCode);
        if (movement.getLegalEntityId() != null && movement.getSkuId() != null
                && movement.getCurrencyCode() != null) {
            return;
        }

        Long tenantId = movement.getTenantId();
        R<MasterInventoryIdentityClient.Identity> response = masterIdentityClient.resolve(
                tenantId, tenantId, movement.getLegalEntityCode(), movement.getSkuCode());
        if (response == null || response.getCode() != 200 || response.getData() == null
                || !tenantId.equals(response.getData().tenantId())) {
            throw new BusinessException(503, "库存移动主数据身份核对失败");
        }
        var identity = response.getData();
        if (movement.getSkuCode().equals(identity.skuCode()) && movement.getSkuId() == null) {
            movement.setSkuId(identity.skuId());
        }
        if (movement.getLegalEntityCode().equals(identity.legalEntityCode())
                && (movement.getLegalEntityId() == null || movement.getLegalEntityId().equals(identity.legalEntityId()))) {
            movement.setLegalEntityId(identity.legalEntityId());
            if (movement.getCurrencyCode() == null && !PROCUREMENT.equals(movement.getSourceDomain())) {
                movement.setCurrencyCode(identity.baseCurrency());
            } else if (movement.getCurrencyCode() != null && identity.baseCurrency() != null
                    && !movement.getCurrencyCode().equals(identity.baseCurrency())) {
                throw new BusinessException(409, "移动价值币种与库存法人本位币不一致");
            }
        }
    }

    /**
     * 为逆向移动保存原已确认移动及原成本币种。
     *
     * @param movement 即将写入的逆向移动
     * @param original 被冲回的原移动
     */
    public void referenceOriginal(InvStockMovement movement, InvStockMovement original) {
        if (!Objects.equals(movement.getTenantId(), original.getTenantId())
                || !Objects.equals(movement.getLegalEntityCode(), original.getLegalEntityCode())
                || !Objects.equals(movement.getSkuCode(), original.getSkuCode())) {
            throw new BusinessException(409, "逆向移动与原动作的租户、法人或 SKU 不一致");
        }
        movement.setReversalOfMovementId(original.getId());
        movement.setReversalOfSourceActionId(original.getSourceActionId());
        movement.setLegalEntityId(original.getLegalEntityId());
        movement.setSkuId(original.getSkuId());
        movement.setCurrencyCode(original.getCurrencyCode());
    }

    /**
     * 发布库存移动确认事件。
     *
     * @param movement 同一库存事务内已写入的移动
     */
    public void publish(InvStockMovement movement) {
        String movementType = eventMovementType(movement);
        if (movementType != null) {
            publish(movement, movementType, null);
        }
    }

    /** 按已确认的盘点原行发布首证事件，金额为零的移动保留库存事实。 */
    public void publishStocktake(InvStockMovement movement, InvStocktake stocktake) {
        if (movement.getValue().signum() == 0) {
            return;
        }
        String type = stocktake.getDifferenceQty().signum() > 0 ? "STOCKTAKE_GAIN" : "STOCKTAKE_LOSS";
        publish(movement, type, stocktake);
    }

    private void publish(InvStockMovement movement, String movementType, InvStocktake stocktake) {
        var builder = InventoryStockMovementEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .eventType(EVENT_TYPE)
                .tenantId(movement.getTenantId())
                .legalEntityId(movement.getLegalEntityId())
                .legalEntityCode(movement.getLegalEntityCode())
                .warehouseId(movement.getWarehouseId())
                .warehouseCode(movement.getWarehouseCode())
                .skuId(movement.getSkuId())
                .skuCode(movement.getSkuCode())
                .batchNo(movement.getBatchNo())
                .movementId(movement.getId())
                .movementType(movementType)
                .quantity(movement.getQuantity().toPlainString())
                .unitCost(movement.getUnitCost() == null ? "0" : movement.getUnitCost().toPlainString())
                .value(movement.getValue() == null ? "0" : movement.getValue().toPlainString())
                .currencyCode(movement.getCurrencyCode())
                .sourceDomain(movement.getSourceDomain())
                .sourceActionId(movement.getSourceActionId())
                .sourceDocumentId(movement.getSourceDocumentId())
                .sourceLineId(movement.getSourceLineId())
                .reversalOfMovementId(movement.getReversalOfMovementId())
                .reversalOfSourceActionId(movement.getReversalOfSourceActionId())
                .postingContract("REVERSAL".equals(movementType) ? "C-14" : null)
                .businessDate(movement.getBusinessDate() == null ? null
                        : movement.getBusinessDate().format(DATE_TIME));
        if (stocktake != null) {
            builder.postingContract(STOCKTAKE_CONTRACT)
                    .stocktakeId(stocktake.getId())
                    .bookQty(stocktake.getBookQty().toPlainString())
                    .actualQty(stocktake.getActualQty().toPlainString())
                    .confirmationReason(stocktake.getReason())
                    .confirmedAt(stocktake.getConfirmedAt().format(DATE_TIME))
                    .confirmedByUserId(stocktake.getConfirmedByUserId())
                    .confirmedBy(stocktake.getConfirmedBy());
        }
        InventoryStockMovementEvent event = builder.build();
        String messageKey = movement.getSourceDomain() + ":" + movement.getSourceActionId()
                + ":" + movementType;
        if (messageKey.codePointCount(0, messageKey.length()) > MAX_MESSAGE_KEY_LENGTH) {
            // 超长运维键使用已保存的移动 ID，事件正文始终保留原动作键。
            messageKey = movement.getSourceDomain() + ":movement:" + movement.getId() + ":" + movementType;
        }
        reliableMessageRelay.send(BINDING, event, movement.getTenantId(), messageKey);
        log.debug("库存移动事件已入 Outbox: movementId={}, type={}",
                movement.getId(), movementType);
    }

    private String eventMovementType(InvStockMovement movement) {
        if (movement == null || !"POSTED".equals(movement.getMovementStatus())) {
            return null;
        }
        String type = movement.getMovementType();
        if (PROCUREMENT.equals(movement.getSourceDomain())) {
            if ("RETURN_OUT".equals(type) && movement.getReversalOfMovementId() != null) {
                return "REVERSAL";
            }
            if ("RELEASE".equals(type)) {
                return type;
            }
        }
        return type != null && POSTING_TYPES.contains(type) ? type : null;
    }
}
