package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinStocktakePending;
import com.omni.finance.mapper.FinStocktakeAccountRuleMapper;
import com.omni.finance.mapper.FinStocktakePendingMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.impl.InventoryPostingEvent.Rejected;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** C-04 盘点首证及待处理子账。调用方持有原收件锁和总账事务。 */
@Component
@RequiredArgsConstructor
class FinanceStocktakePosting {

    private final FinStocktakeAccountRuleMapper rules;
    private final FinStocktakePendingMapper pending;
    private final LedgerPostingService ledgerPosting;

    LedgerDtos.VoucherView post(InventoryPostingEvent event, FinLedger ledger) {
        FinStocktakePending entry = confirmedCount(event, ledger);
        List<FinStocktakePending> previous = pending.selectList(new LambdaQueryWrapper<FinStocktakePending>()
                .eq(FinStocktakePending::getTenantId, entry.getTenantId())
                .and(scope -> scope.eq(FinStocktakePending::getSourceActionId, entry.getSourceActionId())
                        .or().eq(FinStocktakePending::getMovementId, entry.getMovementId()))
                .last("LIMIT 2"));
        if (!previous.isEmpty()) {
            FinStocktakePending existing = previous.getFirst();
            if (previous.size() != 1 || !sameCount(existing, entry)) {
                throw new Rejected("STOCKTAKE_SOURCE_CONFLICT", "盘点确认动作或流水已绑定另一条待处理记录");
            }
            return ledgerPosting.get(entry.getTenantId(), existing.getVoucherId());
        }

        var rule = rules.effective(entry.getTenantId(), ledger.getId(), LedgerPostingService.STOCKTAKE_RULE,
                entry.getBusinessDate());
        if (rule == null || rule.getApprovalRef().isBlank()) {
            throw new Rejected("STOCKTAKE_RULE_UNAVAILABLE", "盘点待处理科目和生效口径尚未批准启用");
        }
        entry.setInventoryAccountCode(rule.getInventoryAccountCode());
        entry.setPendingAccountCode(rule.getPendingAccountCode());
        entry.setApprovalRef(rule.getApprovalRef());
        LedgerDtos.VoucherView voucher = ledgerPosting.postStocktakePending(
                entry.getTenantId(), request(entry, ledger), rule.getVersionNo());
        if (!(LedgerPostingService.STOCKTAKE_RULE + ":v" + rule.getVersionNo()).equals(voucher.getRuleVersion())) {
            throw new Rejected("STOCKTAKE_RULE_CONFLICT", "盘点原凭证与待处理记录的规则版本不一致");
        }
        entry.setVoucherId(voucher.getId());
        entry.setPeriodCode(voucher.getPeriodCode());
        entry.setRuleVersion(voucher.getRuleVersion());
        entry.setPendingAmount(entry.getAmount());
        entry.setStatus("PENDING");
        entry.setVersion(0);
        pending.insert(entry);
        return voucher;
    }

    private FinStocktakePending confirmedCount(InventoryPostingEvent event, FinLedger ledger) {
        if (!"STOCKTAKE".equals(event.sourceDomain()) || !"C-04-STOCKTAKE-v1".equals(event.field("postingContract"))) {
            throw new Rejected("UNDEFINED_STOCKTAKE_RULE", "盘点事件缺少已确认的专用契约");
        }
        Long stocktakeId = event.requireId("stocktakeId");
        BigDecimal book = event.requireStocktakeQuantity("bookQty");
        BigDecimal actual = event.requireStocktakeQuantity("actualQty");
        BigDecimal delta = actual.subtract(book);
        boolean gain = "STOCKTAKE_GAIN".equals(event.movementType());
        BigDecimal amount = event.value();
        LocalDate date = event.businessDate();
        LocalDateTime confirmedAt = event.stocktakeConfirmedAt();
        if (!stocktakeId.toString().equals(event.requireField("sourceLineId", 64))
                || delta.signum() != (gain ? 1 : -1)
                || delta.abs().compareTo(event.requireStocktakeQuantity("quantity")) != 0
                || amount.signum() <= 0 || date.isAfter(confirmedAt.toLocalDate())) {
            throw new Rejected("STOCKTAKE_FACT_CONFLICT", "盘点来源、实际数量或有效日期与调整事实不一致");
        }

        FinStocktakePending entry = new FinStocktakePending();
        entry.setTenantId(event.tenantId());
        entry.setLedgerId(ledger.getId());
        entry.setLegalEntityCode(ledger.getLegalEntityCode());
        entry.setCurrencyCode(ledger.getBaseCurrency());
        entry.setStocktakeId(stocktakeId);
        entry.setMovementId(event.requireId("movementId"));
        entry.setWarehouseCode(event.requireField("warehouseCode", 64));
        entry.setSkuCode(event.requireField("skuCode", 64));
        entry.setBatchNo(event.field("batchNo") == null ? null : event.requireField("batchNo", 64));
        entry.setSourceActionId(event.sourceAction());
        entry.setSourceDocumentId(event.requireField("sourceDocumentId", 64));
        entry.setBusinessDate(date);
        entry.setDirection(gain ? "GAIN" : "LOSS");
        entry.setBookQty(book);
        entry.setActualQty(actual);
        entry.setReason(event.requireField("confirmationReason", 200));
        entry.setConfirmedBy(event.requireField("confirmedBy", 128));
        entry.setConfirmedByUserId(event.field("confirmedByUserId") == null ? null : event.requireId("confirmedByUserId"));
        entry.setConfirmedAt(confirmedAt);
        entry.setAmount(amount);
        return entry;
    }

    private boolean sameCount(FinStocktakePending existing, FinStocktakePending entry) {
        return existing.getLedgerId().equals(entry.getLedgerId())
                && existing.getMovementId().equals(entry.getMovementId())
                && existing.getStocktakeId().equals(entry.getStocktakeId())
                && existing.getSourceActionId().equals(entry.getSourceActionId())
                && existing.getSourceDocumentId().equals(entry.getSourceDocumentId())
                && existing.getDirection().equals(entry.getDirection())
                && existing.getBusinessDate().equals(entry.getBusinessDate())
                && existing.getAmount().compareTo(entry.getAmount()) == 0
                && existing.getBookQty().compareTo(entry.getBookQty()) == 0
                && existing.getActualQty().compareTo(entry.getActualQty()) == 0;
    }

    private LedgerDtos.PostingRequest request(FinStocktakePending entry, FinLedger ledger) {
        boolean gain = "GAIN".equals(entry.getDirection());
        var request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(entry.getLegalEntityCode());
        request.setCurrencyCode(entry.getCurrencyCode());
        request.setBusinessDate(entry.getBusinessDate());
        request.setSourceDomain("STOCKTAKE");
        request.setSourceActionId(entry.getSourceActionId());
        request.setPostingType(LedgerPostingService.STOCKTAKE_PENDING);
        request.setMemo("盘点差异待处理 " + entry.getSourceDocumentId());
        request.setLines(List.of(
                line(entry, gain ? entry.getInventoryAccountCode() : entry.getPendingAccountCode(), true),
                line(entry, gain ? entry.getPendingAccountCode() : entry.getInventoryAccountCode(), false)));
        return request;
    }

    private LedgerDtos.PostingLine line(FinStocktakePending entry, String account, boolean debit) {
        var line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        if (debit) {
            line.setDebit(entry.getAmount());
        } else {
            line.setCredit(entry.getAmount());
        }
        line.setSourceDocumentId(entry.getSourceDocumentId());
        line.setSourceLineId(entry.getStocktakeId().toString());
        return line;
    }
}
