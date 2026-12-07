package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.R;
import com.omni.common.service.erp.OrderOpeningDtos;
import com.omni.finance.client.InventoryInternalClient;
import com.omni.finance.client.ProcurementInternalClient;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.dto.FixedAssetOpeningDtos;
import com.omni.finance.dto.OpeningCutoverDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinOpeningBatch;
import com.omni.finance.entity.FinOpeningSubledgerItem;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinOpeningBatchMapper;
import com.omni.finance.mapper.FinOpeningSubledgerItemMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** 核对批准清单、期初控制科目与各领域的权威回执。 */
@Component
@RequiredArgsConstructor
class OpeningCutoverReview {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final FinOpeningBatchMapper batches;
    private final FinVoucherMapper vouchers;
    private final FinVoucherLineMapper voucherLines;
    private final FinOpeningSubledgerItemMapper subledgerItems;
    private final InventoryInternalClient inventories;
    private final ProcurementInternalClient procurement;
    private final SalesInternalClient sales;
    private final ObjectMapper json;

    @Value("${omni.finance.inventory-warehouse-code:WH-PILOT-01}")
    private String warehouseCode;

    List<OpeningCutoverDtos.Check> check(FinLedger ledger, LocalDate date, OpeningCutoverDtos.Manifest manifest) {
        Scope scope = new Scope(ledger, date);
        LedgerCheck gl = ledger(scope, manifest);
        long tenant = scope.tenant();
        return List.of(gl.check(), inventory(scope, gl, manifest.inventory()),
                subledger(scope, gl, manifest.subledger()), assets(scope, gl, manifest.assets()),
                orders(scope, "PROCUREMENT", manifest.approvalRef(), manifest.procurement(),
                        () -> procurement.openingReceipts(tenant, tenant, scope.entity(), date.toString())),
                orders(scope, "SALES", manifest.approvalRef(), manifest.sales(),
                        () -> sales.openingReceipts(tenant, tenant, scope.entity(), date.toString())));
    }

    private LedgerCheck ledger(Scope scope, OpeningCutoverDtos.Manifest manifest) {
        List<FinVoucher> opening = vouchers.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, scope.tenant()).eq(FinVoucher::getLedgerId, scope.ledger().getId())
                .eq(FinVoucher::getStatus, "POSTED").eq(FinVoucher::getSourceDomain, "OPENING")
                .eq(FinVoucher::getPostingType, "OPENING_BALANCE").eq(FinVoucher::getBusinessDate, scope.date())
                .orderByAsc(FinVoucher::getSourceActionId));
        Map<String, FinOpeningBatch> verified = new LinkedHashMap<>();
        for (FinVoucher voucher : opening) {
            FinOpeningBatch batch = batches.findInLedger(scope.tenant(), scope.ledger().getId(), voucher.getSourceActionId());
            if (batch != null && "IMPORTED".equals(batch.getStatus()) && voucher.getId().equals(batch.getVoucherId())
                    && scope.entity().equals(voucher.getLegalEntityCode()) && scope.currency().equals(voucher.getCurrencyCode())
                    && scope.date().equals(voucher.getVoucherDate()) && voucher.getReversalOf() == null) {
                verified.put(batch.getBatchKey(), batch);
            }
        }
        BigDecimal debit = opening.stream().map(FinVoucher::getTotalDebit).reduce(ZERO, BigDecimal::add);
        BigDecimal credit = opening.stream().map(FinVoucher::getTotalCredit).reduce(ZERO, BigDecimal::add);
        Map<String, BigDecimal> controls = new HashMap<>();
        if (!opening.isEmpty()) {
            List<Long> ids = opening.stream().map(FinVoucher::getId).toList();
            for (FinVoucherLine line : voucherLines.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                    .eq(FinVoucherLine::getTenantId, scope.tenant()).in(FinVoucherLine::getVoucherId, ids)
                    .in(FinVoucherLine::getAccountCode, "1405", "1122", "2202", "1601", "1602", "1603"))) {
                controls.merge(line.getAccountCode(), line.getDebitAmount().subtract(line.getCreditAmount()), BigDecimal::add);
            }
        }
        boolean matched = opening.size() == verified.size() && verified.keySet().equals(new HashSet<>(manifest.ledgerBatchKeys()))
                && equal(debit, manifest.totalDebit()) && equal(credit, manifest.totalDebit())
                && !vouchers.hasNormalCutoverPosting(scope.tenant(), scope.ledger().getId(), scope.date());
        List<String> proofs = opening.stream().map(voucher -> proof(voucher.getSourceActionId(), voucher.getId())).toList();
        var outcome = result("GL", matched, "总账期初借方 " + debit + "，贷方 " + credit
                + "，批准额 " + manifest.totalDebit() + "，已核准批次 " + verified.size() + "/" + opening.size(), proofs);
        return new LedgerCheck(outcome, verified, controls);
    }

    private OpeningCutoverDtos.Check inventory(Scope scope, LedgerCheck gl, OpeningCutoverDtos.InventoryControl approved) {
        String key = approved.batchKey();
        FinOpeningBatch origin = gl.batches().get(key);
        List<String> proofs = origin == null ? List.of() : List.of(proof(key, origin.getVoucherId()));
        if (!equal(gl.balance("1405"), approved.value()) || (!key.isEmpty() && origin == null)) {
            return result("INVENTORY", false, "库存批准金额或批次与 1405 总账来源不一致", proofs);
        }
        long tenant = scope.tenant();
        try {
            if (origin != null) {
                var response = inventories.openingReceipt(tenant, tenant, key);
                if (response == null || response.getCode() != 200) {
                    return unavailable("INVENTORY", proofs);
                }
                var actual = response.getData();
                if (actual == null) {
                    return missing("INVENTORY", proofs);
                }
                proofs = List.of(proof(key, actual.id()), proof(key, origin.getVoucherId()));
                boolean matched = key.equals(actual.batchKey()) && origin.getVoucherId().equals(actual.financeVoucherId())
                        && scope.entity().equals(actual.legalEntityCode()) && scope.currency().equals(actual.currencyCode())
                        && warehouseCode.equals(actual.warehouseCode()) && scope.date().equals(actual.openingDate())
                        && approved.lineCount() == actual.lines().size() && equal(approved.quantity(), actual.totalQuantity())
                        && equal(approved.value(), actual.totalValue());
                if (!matched) {
                    return result("INVENTORY", false, "库存期初回执的范围、数量、行数或金额与批准清单不一致", proofs);
                }
            } else if (approved.lineCount() != 0 || approved.quantity().signum() != 0 || approved.value().signum() != 0) {
                return missing("INVENTORY", proofs);
            }
            var response = inventories.valuation(tenant, tenant, warehouseCode, scope.date().toString());
            var actual = response == null ? null : response.getData();
            if (response == null || response.getCode() != 200 || actual == null) {
                return unavailable("INVENTORY", proofs);
            }
            boolean matched = scope.entity().equals(actual.getLegalEntityCode()) && warehouseCode.equals(actual.getWarehouseCode())
                    && scope.date().toString().equals(actual.getEffectiveAsOfDate()) && Boolean.TRUE.equals(actual.getValuationComplete())
                    && equal(approved.quantity(), actual.getTotalQty()) && equal(approved.value(), actual.getTotalValue())
                    && equal(ZERO, actual.getPendingQty());
            return result("INVENTORY", matched, "切换日仓库 " + warehouseCode + " 数量 " + actual.getTotalQty()
                    + "，价值 " + actual.getTotalValue() + "，待检 " + actual.getPendingQty(), proofs);
        } catch (FeignException exception) {
            return unavailable("INVENTORY", proofs);
        }
    }

    private OpeningCutoverDtos.Check subledger(Scope scope, LedgerCheck gl, OpeningCutoverDtos.SubledgerControl approved) {
        FinOpeningBatch origin = gl.batches().get(approved.batchKey());
        List<String> proofs = origin == null ? List.of() : List.of(proof(origin.getBatchKey(), origin.getVoucherId()));
        if (!equal(gl.balance("1122"), approved.receivable()) || !equal(gl.balance("2202").negate(), approved.payable())
                || (!approved.batchKey().isEmpty() && origin == null)) {
            return result("AR_AP", false, "批准的应收应付金额或凭证与 1122、2202 控制额不一致", proofs);
        }
        if (origin == null) {
            return result("AR_AP", approved.receivableCount() == 0 && approved.payableCount() == 0,
                    "总账应收应付控制额均为零，按批准清单核对未清行数", proofs);
        }
        if (origin.getSubledgerSha256() == null) {
            return missing("AR_AP", proofs);
        }
        List<FinOpeningSubledgerItem> items = subledgerItems.selectList(new LambdaQueryWrapper<FinOpeningSubledgerItem>()
                .eq(FinOpeningSubledgerItem::getTenantId, scope.tenant())
                .eq(FinOpeningSubledgerItem::getLedgerId, scope.ledger().getId())
                .eq(FinOpeningSubledgerItem::getOpeningBatchId, origin.getId()));
        var ar = items.stream().filter(item -> "AR".equals(item.getSide())).toList();
        var ap = items.stream().filter(item -> "AP".equals(item.getSide())).toList();
        BigDecimal receivable = ar.stream().map(FinOpeningSubledgerItem::getOutstandingAmount).reduce(ZERO, BigDecimal::add);
        BigDecimal payable = ap.stream().map(FinOpeningSubledgerItem::getOutstandingAmount).reduce(ZERO, BigDecimal::add);
        boolean matched = ar.size() == approved.receivableCount() && ap.size() == approved.payableCount()
                && equal(approved.receivable(), receivable) && equal(approved.payable(), payable);
        return result("AR_AP", matched, "应收 " + ar.size() + " 行共 " + receivable + "，应付 " + ap.size() + " 行共 " + payable, proofs);
    }

    private OpeningCutoverDtos.Check assets(Scope scope, LedgerCheck gl, OpeningCutoverDtos.AssetControl approved) {
        FinOpeningBatch origin = gl.batches().get(approved.batchKey());
        List<String> proofs = origin == null ? List.of() : List.of(proof(origin.getBatchKey(), origin.getVoucherId()));
        if (!equal(gl.balance("1601"), approved.originalCost()) || !equal(gl.balance("1602").negate(), approved.accumulated())
                || gl.balance("1603").signum() != 0 || (!approved.batchKey().isEmpty() && origin == null)) {
            return result("ASSET", false, "资产批准原值、累计折旧、减值或批次与总账不一致", proofs);
        }
        if (origin == null) {
            return result("ASSET", approved.assetCount() == 0, "总账资产控制额为零，按批准清单核对资产卡数", proofs);
        }
        if (origin.getFixedAssetReceipt() == null) {
            return missing("ASSET", proofs);
        }
        try {
            var actual = json.readValue(origin.getFixedAssetReceipt(), FixedAssetOpeningDtos.Receipt.class);
            boolean matched = "MATCHED".equals(actual.status()) && origin.getVoucherId().equals(actual.openingVoucherId())
                    && scope.ledger().getLedgerCode().equals(actual.ledgerCode()) && scope.entity().equals(actual.legalEntityCode())
                    && scope.currency().equals(actual.currencyCode()) && scope.date().equals(actual.openingDate())
                    && approved.assetCount() == actual.assets().size() && equal(approved.originalCost(), actual.originalCost())
                    && equal(approved.accumulated(), actual.accumulatedDepreciation());
            return result("ASSET", matched, "固定资产 " + actual.assets().size() + " 张，原值 " + actual.originalCost()
                    + "，累计折旧 " + actual.accumulatedDepreciation(), proofs);
        } catch (JsonProcessingException exception) {
            return unavailable("ASSET", proofs);
        }
    }

    private OpeningCutoverDtos.Check orders(Scope scope, String domain, String approvalRef,
                                          OpeningCutoverDtos.OrderControl approved,
                                          Supplier<R<List<OrderOpeningDtos.CutoverReceipt>>> read) {
        try {
            var response = read.get();
            if (response == null || response.getCode() != 200 || response.getData() == null) {
                return unavailable(domain, List.of());
            }
            var actual = response.getData();
            if (actual.isEmpty() && approved.orderCount() != 0) {
                return missing(domain, List.of());
            }
            long orderCount = actual.stream().mapToLong(OrderOpeningDtos.CutoverReceipt::orderCount).sum();
            long lineCount = actual.stream().mapToLong(OrderOpeningDtos.CutoverReceipt::openLineCount).sum();
            BigDecimal amount = actual.stream().map(row -> new BigDecimal(row.netAmount())).reduce(ZERO, BigDecimal::add);
            boolean matched = orderCount == approved.orderCount() && lineCount == approved.openLineCount()
                    && equal(approved.netAmount(), amount) && actual.stream().allMatch(row -> scope.entity().equals(row.legalEntityCode())
                    && scope.currency().equals(row.currencyCode()) && scope.date().equals(row.cutoverDate())
                    && approvalRef.equals(row.approvalRef()));
            return result(domain, matched, "订单 " + orderCount + " 张，待履约 " + lineCount + " 行，未税 " + amount,
                    actual.stream().map(row -> proof(row.batchKey(), row.id())).toList());
        } catch (FeignException exception) {
            return unavailable(domain, List.of());
        }
    }

    private static OpeningCutoverDtos.Check result(String domain, boolean matched, String detail, List<String> evidence) {
        return new OpeningCutoverDtos.Check(domain, matched ? "MATCHED" : "MISMATCH", detail, evidence);
    }

    private static OpeningCutoverDtos.Check missing(String domain, List<String> evidence) {
        return new OpeningCutoverDtos.Check(domain, "MISSING", "缺少已完成的同范围期初回执", evidence);
    }

    private static OpeningCutoverDtos.Check unavailable(String domain, List<String> evidence) {
        return new OpeningCutoverDtos.Check(domain, "UNAVAILABLE", "当前回执不可核实，请按原键复查", evidence);
    }

    private static boolean equal(BigDecimal expected, BigDecimal actual) {
        return expected.compareTo(actual) == 0;
    }

    private static boolean equal(BigDecimal expected, String actual) {
        return actual != null && equal(expected, new BigDecimal(actual));
    }

    private static String proof(String key, Long id) {
        return key + " / " + id;
    }

    private record Scope(FinLedger ledger, LocalDate date) {
        Long tenant() { return ledger.getTenantId(); }
        String entity() { return ledger.getLegalEntityCode(); }
        String currency() { return ledger.getBaseCurrency(); }
    }

    private record LedgerCheck(OpeningCutoverDtos.Check check, Map<String, FinOpeningBatch> batches,
                               Map<String, BigDecimal> balances) {
        BigDecimal balance(String account) { return balances.getOrDefault(account, ZERO); }
    }
}
