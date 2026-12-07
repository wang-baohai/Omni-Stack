package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.R;
import com.omni.finance.client.MasterInventoryIdentityClient;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.ProcurementMatchDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinMatchQuota;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinMatchQuotaMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.impl.InventoryPostingEvent.Rejected;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** 按实际库存身份和已定义会计规则生成过账请求。 */
@Component
@RequiredArgsConstructor
class InventoryPostingResolver {

    private final MasterInventoryIdentityClient masterIdentity;
    private final FinLedgerMapper ledgerMapper;
    private final FinMatchQuotaMapper quotaMapper;
    private final FinVoucherMapper voucherMapper;
    private final ProcurementInternalClient procurement;

    boolean ignored(InventoryPostingEvent event) {
        if (!"REVERSAL".equals(event.movementType())) {
            return event.hasNoAccountingPosting();
        }
        if (!"PROCUREMENT".equals(event.sourceDomain()) || !"C-14".equals(event.field("postingContract"))) {
            throw new Rejected("UNDEFINED_REVERSAL_RULE", "库存冲回缺少已确认的原过账规则");
        }
        requireOriginalReceipt(event);
        return true;
    }

    FinLedger route(InventoryPostingEvent event) {
        event.requireId("movementId");
        event.requireId("warehouseId");
        String legalEntityCode = event.requireField("legalEntityCode", 64);
        String skuCode = event.requireField("skuCode", 64);
        String currency = event.field("currencyCode");
        if (currency == null || !currency.matches("[A-Z]{3}")) {
            throw new Rejected("STOCK_CURRENCY_UNVERIFIED", "库存事件金额缺少可核对的币种");
        }
        Long tenant = event.tenantId();
        R<MasterInventoryIdentityClient.Identity> response = masterIdentity.resolve(tenant, tenant, legalEntityCode, skuCode);
        if (response == null || response.getCode() != 200) {
            throw new IllegalStateException("Master 库存身份接口暂不可用");
        }
        var identity = response.getData();
        if (identity == null || !tenant.equals(identity.tenantId())
                || !legalEntityCode.equals(identity.legalEntityCode()) || !skuCode.equals(identity.skuCode())) {
            throw new Rejected("STOCK_IDENTITY_UNVERIFIED", "租户内缺少有效的库存法人或 SKU 映射");
        }
        requireMatchingId(event, "legalEntityId", identity.legalEntityId());
        requireMatchingId(event, "skuId", identity.skuId());
        if (!currency.equals(identity.baseCurrency())) {
            throw new Rejected("STOCK_CURRENCY_CONFLICT", "库存事件币种与核实的法人本位币不一致");
        }
        List<FinLedger> ledgers = ledgerMapper.selectList(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenant)
                .eq(FinLedger::getLegalEntityCode, legalEntityCode)
                .eq(FinLedger::getBaseCurrency, currency)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 2"));
        if (ledgers.isEmpty()) {
            throw new Rejected("NO_MATCHING_LEDGER", "尚无匹配租户、法人和本位币的启用账簿");
        }
        if (ledgers.size() != 1) {
            throw new Rejected("AMBIGUOUS_LEDGER", "同法人和本位币存在多个账簿，须明确有效映射");
        }
        return ledgers.getFirst();
    }

    LedgerDtos.PostingRequest request(InventoryPostingEvent event, FinLedger ledger) {
        Rule rule = ruleFor(event);
        BigDecimal value = event.value();
        if (value.signum() == 0) {
            return null;
        }
        LedgerDtos.PostingRequest request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(ledger.getLegalEntityCode());
        request.setCurrencyCode(ledger.getBaseCurrency());
        request.setSourceDomain(event.sourceDomain());
        request.setSourceActionId(event.sourceAction());
        request.setPostingType(event.postingType());
        request.setBusinessDate(event.businessDate());
        request.setMemo("库存移动 " + event.requireId("movementId") + " " + event.movementType());
        String documentId = optionalReference(event, "sourceDocumentId");
        String lineId = optionalReference(event, "sourceLineId");
        request.setLines(List.of(line(rule.debit(), value, documentId, lineId, true),
                line(rule.credit(), value, documentId, lineId, false)));
        return request;
    }

    void checkPurchaseReturn(InventoryPostingEvent event, FinLedger ledger) {
        requireOriginalReceipt(event);
        Long poLineId = event.requireId("purchaseOrderLineId");
        Long tenant = event.tenantId();
        quotaMapper.insertIgnore(tenant, ledger.getId(), poLineId);
        FinMatchQuota quota = quotaMapper.selectForUpdate(tenant, ledger.getId(), poLineId);
        if (quota == null || quota.getDeleted() != 0) {
            throw new Rejected("PURCHASE_RETURN_CREDIT_PENDING", "当前采购行匹配状态无法核对");
        }
        if (quota.getMatchedQty().signum() > 0
                && quota.getMatchedQty().compareTo(remainingAfterReturn(event, poLineId)) > 0) {
            throw new Rejected("PURCHASE_RETURN_CREDIT_PENDING", "净合格实收不足以覆盖已匹配数量，等待原票红字核对");
        }
        requirePurchaseReturnAccrual(event, ledger);
    }

    private BigDecimal remainingAfterReturn(InventoryPostingEvent event, Long poLineId) {
        var tenant = event.tenantId();
        ProcurementMatchDtos.ReturnMatchContext source;
        try {
            var response = procurement.returnMatchContext(tenant, tenant, event.sourceAction());
            source = response == null || response.getCode() != 200 ? null : response.getData();
        } catch (FeignException exception) {
            throw returnSourceUnavailable();
        }
        if (source == null || source.line() == null || !poLineId.equals(source.line().getPoLineId())
                || !event.sourceAction().equals(source.requestId())
                || !Objects.equals(event.field("returnNo"), source.returnNo())
                || !event.requireField("sourceDocumentId", 64).equals(source.returnNo())
                || !event.requireId("sourceLineId").equals(source.receiptLineId())
                || !event.requireField("legalEntityCode", 64).equals(source.legalEntityCode())
                || !event.requireField("warehouseCode", 64).equals(source.warehouseCode())
                || !Objects.equals(event.field("currencyCode"), source.currencyCode())) {
            throw returnSourceUnavailable();
        }
        BigDecimal quantity = new BigDecimal(source.quantity());
        if (quantity.signum() <= 0 || event.field("quantity") != null
                && quantity.compareTo(event.supplierReturnQuantity()) != 0) {
            throw returnSourceUnavailable();
        }
        BigDecimal eligible = new BigDecimal(source.line().getInvoiceEligibleQty());
        if ("CONFIRMED".equals(source.status())
                && event.requireId("movementId").equals(source.movementId())
                && event.requireId("reversalOfMovementId").equals(source.originalMovementId())
                && Objects.equals(event.field("reversalOfSourceActionId"), source.originalReceiptActionId())
                && source.value() != null && event.value().compareTo(new BigDecimal(source.value())) == 0) {
            return eligible;
        }
        if ("REQUESTED".equals(source.status()) && source.line().getRequestedReturnQty() != null
                && new BigDecimal(source.line().getRequestedReturnQty()).compareTo(quantity) >= 0) {
            // Inventory 已确认实物退回，采购快照尚未计入当前动作时先扣减一次。
            return eligible.subtract(quantity).max(BigDecimal.ZERO);
        }
        throw returnSourceUnavailable();
    }

    private static Rejected returnSourceUnavailable() {
        return new Rejected("PURCHASE_RETURN_SOURCE_PENDING", "采购端原退货和匹配范围暂不可核对，请按原动作接续");
    }

    void requirePurchaseReturnAccrual(InventoryPostingEvent event, FinLedger ledger) {
        String originalAction = requireOriginalReceipt(event);
        FinVoucher accrual = voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, event.tenantId())
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getSourceDomain, "PROCUREMENT")
                .eq(FinVoucher::getSourceActionId, originalAction)
                .eq(FinVoucher::getPostingType, "GOODS_RECEIPT_ACCRUAL")
                .eq(FinVoucher::getStatus, "POSTED")
                .last("LIMIT 1"));
        if (accrual == null || accrual.getTotalCredit().compareTo(event.value()) < 0) {
            throw new Rejected("PURCHASE_RETURN_ACCRUAL_PENDING", "缺少同账簿的原收货暂估凭证或原暂估金额不足");
        }
    }

    private static Rule ruleFor(InventoryPostingEvent event) {
        Rule rule = switch (event.movementType()) {
            case "RECEIPT_AVAILABLE", "RELEASE" -> new Rule("PROCUREMENT", "1405", "2202.01");
            case "ISSUE" -> new Rule("SALES", "6401", "1405");
            case "RETURN_IN" -> new Rule("SALES", "1405", "6401");
            case "PROD_ISSUE" -> new Rule("MANUFACTURING", "5001", "1405");
            case "PROD_RETURN", "FG_RECEIPT" -> new Rule("MANUFACTURING", "1405", "5001");
            case "RETURN_OUT" -> new Rule("PROCUREMENT_RETURN", "2202.01", "1405");
            default -> throw new Rejected("UNDEFINED_MOVEMENT_RULE", "未定义库存移动的自动过账规则");
        };
        if (!rule.sourceDomain().equals(event.sourceDomain())
                || "RETURN_OUT".equals(event.movementType())
                && (!event.supplierReturn() || !"CONFIRMED".equals(event.field("status")))) {
            throw new Rejected("UNDEFINED_SOURCE_RULE", "来源域或库存确认状态不适用该过账规则");
        }
        return rule;
    }

    private static void requireMatchingId(InventoryPostingEvent event, String field, Long resolvedId) {
        if (resolvedId == null || resolvedId <= 0
                || event.field(field) != null && !resolvedId.equals(event.requireId(field))) {
            throw new Rejected("STOCK_IDENTITY_CONFLICT", "库存事件的 " + field + " 与 Master 身份不一致");
        }
    }

    private static String requireOriginalReceipt(InventoryPostingEvent event) {
        event.requireId("reversalOfMovementId");
        String receiptLine = event.requireField("sourceLineId", 64);
        String originalAction = event.requireField("reversalOfSourceActionId", 128);
        if (!originalAction.equals(receiptLine + ":RECEIPT") && !originalAction.equals(receiptLine + ":RELEASE")) {
            throw new Rejected("PURCHASE_RETURN_ORIGIN_UNVERIFIED", "退货与已确认的原收货来源动作不一致");
        }
        return originalAction;
    }

    private static String optionalReference(InventoryPostingEvent event, String field) {
        return event.field(field) == null ? null : event.requireField(field, 64);
    }

    private static LedgerDtos.PostingLine line(String accountCode, BigDecimal amount, String documentId,
                                                String sourceLineId, boolean debit) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        if (debit) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        line.setSourceDocumentId(documentId);
        line.setSourceLineId(sourceLineId);
        return line;
    }

    private record Rule(String sourceDomain, String debit, String credit) {
    }
}
