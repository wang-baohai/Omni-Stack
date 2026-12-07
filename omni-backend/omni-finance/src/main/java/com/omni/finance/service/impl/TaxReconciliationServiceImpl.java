package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.dto.TaxReconciliationDtos;
import com.omni.finance.dto.TaxReconciliationDtos.Group;
import com.omni.finance.dto.TaxReconciliationDtos.Receipt;
import com.omni.finance.dto.TaxReconciliationDtos.Scope;
import com.omni.finance.dto.TaxReconciliationDtos.Totals;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinTaxReceipt;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinTaxReceiptMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.TaxReconciliationService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 核对单账簿的外部有效票据、内部入账凭证与申报交接范围。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaxReconciliationServiceImpl implements TaxReconciliationService {
    private static final int MAX_SCOPED_VERSIONS = 5000;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Totals ZERO = new Totals(0, "0.00", "0.00", "0.00");
    private static final Comparator<Group> GROUP_ORDER = Comparator.comparing(Group::direction)
            .thenComparing(Group::kind).thenComparing(Group::invoiceType);

    private final TaxLedgerScope ledgerScope;
    private final FinTaxReceiptMapper receipts;
    private final FinVoucherMapper vouchers;
    private final ObjectMapper json;

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TaxReconciliationDtos.Report preview(TaxReconciliationDtos.Preview batch) {
        var ledger = ledgerScope.authorizedLedger();
        LocalDateTime checkedAt = LocalDateTime.now();
        Scope scope = batch.scope();
        validateScope(ledger, scope, checkedAt);
        var external = externalReceipts(batch);
        var internal = scopedReceipts(ledger, scope, external.keySet());
        var voucherById = scopedVouchers(ledger, internal);
        var filing = handoffTotals(scope, batch.handoff());

        var byReceiptNo = internal.stream().collect(Collectors.groupingBy(record -> record.receipt.externalReceiptNo()));
        Set<String> receiptNos = new TreeSet<>(external.keySet());
        receiptNos.addAll(byReceiptNo.keySet());
        Map<Group, Totals> externalTotals = new LinkedHashMap<>();
        Map<Group, Totals> postedTotals = new LinkedHashMap<>();
        List<TaxReconciliationDtos.Row> rows = new ArrayList<>();
        for (String number : receiptNos) {
            Receipt outside = external.get(number);
            if (outside != null) {
                add(externalTotals, outside);
            }
            var versions = byReceiptNo.getOrDefault(number, List.of());
            var valid = versions.stream().filter(record -> record.inScope && record.confirmed()).toList();
            Candidate selected = select(versions, valid, outside);
            FinVoucher voucher = selected == null || selected.row.getPostingVoucherId() == null ? null
                    : voucherById.get(selected.row.getPostingVoucherId());
            var issues = issues(outside, selected, valid.size(), voucher, scope.accountingPeriod());
            if (valid.size() == 1 && linkedVoucher(selected, voucher)
                    && scope.accountingPeriod().equals(voucher.getPeriodCode())) {
                add(postedTotals, selected.receipt);
            }
            var history = versions.stream().map(candidate -> new TaxReconciliationDtos.Version(
                    candidate.row.getId(), candidate.receipt.receiptVersion(), candidate.row.getStatus())).toList();
            rows.add(new TaxReconciliationDtos.Row(number, outside, bookReceipt(selected, voucher), history, issues));
        }

        List<String> issues = new ArrayList<>();
        if (receiptNos.isEmpty()) {
            issues.add("EMPTY_BATCH");
        }
        if (batch.handoff() == null || !"ACCEPTED".equals(batch.handoff().status())) {
            issues.add("HANDOFF_UNCONFIRMED");
        } else if (!filing.equals(externalTotals)) {
            issues.add("HANDOFF_TOTAL_MISMATCH");
        }
        Set<Group> groups = new TreeSet<>(GROUP_ORDER);
        groups.addAll(externalTotals.keySet());
        groups.addAll(postedTotals.keySet());
        groups.addAll(filing.keySet());
        var summary = groups.stream().map(group -> new TaxReconciliationDtos.Summary(group,
                externalTotals.getOrDefault(group, ZERO), postedTotals.getOrDefault(group, ZERO),
                batch.handoff() == null ? null : filing.getOrDefault(group, ZERO))).toList();
        boolean aligned = issues.isEmpty() && rows.stream().allMatch(row -> row.issues().isEmpty());
        String inputSha256 = TaxReceiptServiceImpl.sha256(json.writeValueAsString(batch));
        String status = aligned ? "ALIGNED" : "REVIEW_REQUIRED";
        Metrics.counter("omni.finance.tax.reconciliation", "result", aligned ? "aligned" : "review_required").increment();
        log.info("外部票据批次对账已核对 inputSha256={}, status={}, receiptCount={}", inputSha256, status, rows.size());
        return new TaxReconciliationDtos.Report(scope, ledger.getLedgerCode(), checkedAt.format(DATE_TIME),
                inputSha256, status, batch.handoff(), issues, summary, rows);
    }

    private static void validateScope(FinLedger ledger, Scope scope, LocalDateTime checkedAt) {
        if (!ledger.getLegalEntityCode().equals(scope.legalEntityCode())
                || !ledger.getBaseCurrency().equals(scope.currencyCode())) {
            throw new BusinessException(409, "对账法人或币种与当前账簿不符");
        }
        if (scope.invoiceThrough().isBefore(scope.invoiceFrom()) || scope.invoiceThrough().isAfter(scope.invoiceFrom().plusDays(30))
                || scope.exportedAt().isAfter(checkedAt) || scope.invoiceThrough().isAfter(scope.exportedAt().toLocalDate())) {
            throw new BusinessException(400, "开票范围须位于 31 天内，截止日期须在实际外部导出时点内");
        }
    }

    private static Map<String, Receipt> externalReceipts(TaxReconciliationDtos.Preview batch) {
        Map<String, Receipt> external = new LinkedHashMap<>();
        for (Receipt receipt : batch.receipts()) {
            if (!inScope(receipt, batch.scope()) || !balanced(receipt.kind(), receipt.netAmount(), receipt.taxAmount(), receipt.grossAmount())
                    || "CREDIT".equals(receipt.kind()) != (receipt.originalReceiptNo() != null && !receipt.originalReceiptNo().isBlank())
                    || receipt.externalReceiptNo().equals(receipt.originalReceiptNo())) {
                throw new BusinessException(400, "外部清单存在范围、金额或红字原票无效的记录");
            }
            if (external.putIfAbsent(receipt.externalReceiptNo(), receipt) != null) {
                throw new BusinessException(400, "外部清单中每个票号只保留一个有效版本");
            }
        }
        return external;
    }

    private static Map<Group, Totals> handoffTotals(Scope scope, TaxReconciliationDtos.Handoff handoff) {
        Map<Group, Totals> grouped = new LinkedHashMap<>();
        if (handoff == null) {
            return grouped;
        }
        for (var row : handoff.groups()) {
            var amounts = new Totals(row.count(), decimal(row.netAmount()).toPlainString(),
                    decimal(row.taxAmount()).toPlainString(), decimal(row.grossAmount()).toPlainString());
            if (!scope.invoiceTypes().contains(row.group().invoiceType())
                    || scope.direction() != null && !scope.direction().equals(row.group().direction())
                    || !balanced(row.group().kind(), amounts.netAmount(), amounts.taxAmount(), amounts.grossAmount())
                    || grouped.putIfAbsent(row.group(), amounts) != null) {
                throw new BusinessException(400, "申报交接汇总存在范围、金额不符或重复分组");
            }
        }
        return grouped;
    }

    private List<Candidate> scopedReceipts(FinLedger ledger, Scope scope, Set<String> requested) {
        var effectiveDates = "JSON_UNQUOTE(JSON_EXTRACT(content_json, '$.invoiceDate')) BETWEEN {0} AND {1}";
        var invoiceTypes = "JSON_CONTAINS({0}, JSON_EXTRACT(content_json, '$.invoiceType'))";
        var found = receipts.selectList(new LambdaQueryWrapper<FinTaxReceipt>()
                .eq(FinTaxReceipt::getTenantId, ledger.getTenantId()).eq(FinTaxReceipt::getLedgerId, ledger.getId())
                .eq(FinTaxReceipt::getProviderCode, scope.providerCode())
                .and(window -> window.nested(in -> in.apply(effectiveDates, scope.invoiceFrom().toString(), scope.invoiceThrough().toString())
                                .apply(invoiceTypes, json.writeValueAsString(scope.invoiceTypes()))
                                .apply(scope.direction() != null,
                                        "JSON_UNQUOTE(JSON_EXTRACT(content_json, '$.direction')) = {0}", scope.direction()))
                        .or(!requested.isEmpty(), exact -> exact.in(FinTaxReceipt::getExternalReceiptNo, requested)))
                .orderByAsc(FinTaxReceipt::getExternalReceiptNo, FinTaxReceipt::getId)
                .last("LIMIT " + (MAX_SCOPED_VERSIONS + 1)));
        if (found.size() > MAX_SCOPED_VERSIONS) {
            throw new BusinessException(400, "对账范围过大，请按开票日期或票种拆分批次");
        }
        return found.stream().map(row -> {
            var stored = json.readValue(row.getContentJson(), TaxReceiptDtos.Import.class);
            var receipt = new Receipt(stored.externalReceiptNo(), stored.receiptVersion(), stored.direction(), stored.kind(),
                    stored.invoiceType(), stored.invoiceDate(), stored.originalReceiptNo(), stored.originalSha256(),
                    stored.netAmount(), stored.taxAmount(), stored.grossAmount());
            return new Candidate(row, stored, receipt, inScope(receipt, scope));
        }).toList();
    }

    private Map<Long, FinVoucher> scopedVouchers(FinLedger ledger, List<Candidate> candidates) {
        var ids = candidates.stream().map(record -> record.row.getPostingVoucherId()).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return vouchers.selectList(new LambdaQueryWrapper<FinVoucher>().eq(FinVoucher::getTenantId, ledger.getTenantId())
                        .eq(FinVoucher::getLedgerId, ledger.getId()).in(FinVoucher::getId, ids))
                .stream().collect(Collectors.toMap(FinVoucher::getId, Function.identity()));
    }

    private static boolean inScope(Receipt receipt, Scope scope) {
        return (scope.direction() == null || scope.direction().equals(receipt.direction()))
                && scope.invoiceTypes().contains(receipt.invoiceType()) && !receipt.invoiceDate().isBefore(scope.invoiceFrom())
                && !receipt.invoiceDate().isAfter(scope.invoiceThrough());
    }

    private static Candidate select(List<Candidate> versions, List<Candidate> effective, Receipt outside) {
        if (effective.size() == 1) {
            return effective.getFirst();
        }
        if (outside != null) {
            return versions.stream().filter(record -> outside.receiptVersion().equals(record.receipt.receiptVersion()))
                    .findFirst().orElse(versions.isEmpty() ? null : versions.getLast());
        }
        return versions.isEmpty() ? null : versions.getLast();
    }

    private static List<String> issues(Receipt outside, Candidate selected, int validVersions, FinVoucher voucher, String period) {
        List<String> issues = new ArrayList<>();
        if (outside == null) {
            issues.add("EXTERNAL_MISSING");
        }
        if (selected == null) {
            issues.add("ERP_MISSING");
            return issues;
        }
        if (validVersions > 1) {
            issues.add("ERP_MULTIPLE_VERSIONS");
        }
        if (!selected.inScope) {
            issues.add("ERP_OUTSIDE_SCOPE");
        }
        Receipt book = selected.receipt;
        if (outside != null) {
            if (!outside.receiptVersion().equals(book.receiptVersion())) {
                issues.add("VERSION_MISMATCH");
            }
            if (!key(outside).equals(key(book)) || !outside.invoiceDate().equals(book.invoiceDate())
                    || !Objects.equals(outside.originalReceiptNo(), book.originalReceiptNo())) {
                issues.add("RECEIPT_MISMATCH");
            }
            if (outside.originalSha256() != null && !outside.originalSha256().equalsIgnoreCase(book.originalSha256())) {
                issues.add("SOURCE_HASH_MISMATCH");
            }
            if (!amounts(outside).equals(amounts(book))) {
                issues.add("AMOUNT_MISMATCH");
            }
        }
        if (!selected.confirmed()) {
            issues.add("ERP_UNCONFIRMED");
        } else if (selected.row.getPostingVoucherId() == null) {
            issues.add("ERP_UNPOSTED");
        } else if (!linkedVoucher(selected, voucher)) {
            issues.add("VOUCHER_MISMATCH");
        } else if (!period.equals(voucher.getPeriodCode())) {
            issues.add("CROSS_PERIOD");
        }
        return issues;
    }

    private static boolean linkedVoucher(Candidate selected, FinVoucher voucher) {
        if (voucher == null || !"POSTED".equals(voucher.getStatus())
                || !selected.stored.legalEntityCode().equals(voucher.getLegalEntityCode())
                || !selected.stored.currencyCode().equals(voucher.getCurrencyCode())
                || voucher.getTotalDebit().compareTo(voucher.getTotalCredit()) != 0) {
            return false;
        }
        if ("CREDIT".equals(selected.receipt.kind())) {
            return "PROCUREMENT_RETURN".equals(voucher.getSourceDomain()) && "PURCHASE_RETURN".equals(voucher.getPostingType())
                    && Objects.equals(selected.stored.returnActionId(), voucher.getSourceActionId());
        }
        String type = "PURCHASE".equals(selected.receipt.direction()) ? LedgerPostingService.TAX_PURCHASE_INVOICE
                : LedgerPostingService.TAX_SALES_INVOICE;
        return LedgerPostingService.TAX_RECEIPT.equals(voucher.getSourceDomain()) && type.equals(voucher.getPostingType())
                && selected.row.getId().toString().equals(voucher.getSourceActionId())
                && voucher.getTotalDebit().compareTo(decimal(selected.receipt.grossAmount())) == 0;
    }

    private static TaxReconciliationDtos.BookReceipt bookReceipt(Candidate selected, FinVoucher voucher) {
        if (selected == null) {
            return null;
        }
        var row = selected.row;
        var orders = selected.stored.lines().stream().map(TaxReceiptDtos.Line::sourceOrderId).distinct().toList();
        return new TaxReconciliationDtos.BookReceipt(row.getId(), selected.receipt, row.getStatus(), row.getReason(), row.getContentSha256(),
                orders, row.getPostingVoucherId(), voucher == null ? null : voucher.getVoucherNo(),
                voucher == null ? null : voucher.getPeriodCode());
    }

    private static boolean balanced(String kind, String net, String tax, String gross) {
        var principal = decimal(net);
        var vat = decimal(tax);
        return principal.add(vat).compareTo(decimal(gross)) == 0
                && ("CREDIT".equals(kind) ? principal.signum() <= 0 && vat.signum() <= 0
                : principal.signum() >= 0 && vat.signum() >= 0);
    }

    private static Group key(Receipt receipt) {
        return new Group(receipt.direction(), receipt.kind(), receipt.invoiceType());
    }

    private static Totals amounts(Receipt receipt) {
        return new Totals(1, decimal(receipt.netAmount()).toPlainString(), decimal(receipt.taxAmount()).toPlainString(),
                decimal(receipt.grossAmount()).toPlainString());
    }

    private static void add(Map<Group, Totals> grouped, Receipt receipt) {
        grouped.merge(key(receipt), amounts(receipt), (left, right) -> new Totals(left.count() + right.count(),
                decimal(left.netAmount()).add(decimal(right.netAmount())).toPlainString(),
                decimal(left.taxAmount()).add(decimal(right.taxAmount())).toPlainString(),
                decimal(left.grossAmount()).add(decimal(right.grossAmount())).toPlainString()));
    }

    private static BigDecimal decimal(String money) {
        return new BigDecimal(money).setScale(2);
    }

    private record Candidate(FinTaxReceipt row, TaxReceiptDtos.Import stored, Receipt receipt, boolean inScope) {
        private boolean confirmed() {
            return "MATCHED".equals(row.getStatus()) || "CREDIT_POSTED".equals(row.getStatus());
        }
    }
}
