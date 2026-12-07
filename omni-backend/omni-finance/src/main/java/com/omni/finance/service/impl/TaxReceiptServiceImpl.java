package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinSupplierCredit;
import com.omni.finance.entity.FinSupplierCreditSettlement;
import com.omni.finance.entity.FinTaxConfiguration;
import com.omni.finance.entity.FinTaxReceipt;
import com.omni.finance.entity.FinTaxReceiptConflict;
import com.omni.finance.mapper.FinTaxConfigurationMapper;
import com.omni.finance.mapper.FinSupplierCreditMapper;
import com.omni.finance.mapper.FinSupplierCreditSettlementMapper;
import com.omni.finance.mapper.FinTaxReceiptConflictMapper;
import com.omni.finance.mapper.FinTaxReceiptMapper;
import com.omni.finance.service.TaxReceiptService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 保留原票据、核对状态和可追溯的不同内容，远程核对位于写入事务之外。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaxReceiptServiceImpl implements TaxReceiptService {
    private static final String CONFLICT = "相同外部票据版本的内容不一致";

    private final TaxLedgerScope ledgerScope;
    private final FinTaxConfigurationMapper configurations;
    private final FinTaxReceiptMapper receipts;
    private final FinTaxReceiptConflictMapper conflicts;
    private final FinSupplierCreditMapper supplierCredits;
    private final FinSupplierCreditSettlementMapper creditSettlements;
    private final TaxReceiptMatcher matcher;
    private final ObjectMapper json;
    private final PlatformTransactionManager transactions;

    /** {@inheritDoc} */
    @Override
    public TaxReceiptDtos.View receive(TaxReceiptDtos.Import request) {
        FinLedger ledger = ledgerScope.authorizedLedger();
        if (!ledger.getLegalEntityCode().equals(request.legalEntityCode())
                || !ledger.getBaseCurrency().equals(request.currencyCode())) {
            metric("rejected");
            throw new BusinessException(409, "外部票据法人或币种与试点账簿不符");
        }
        TaxReceiptDtos.Import canonical = normalized(request);
        String digest = digest(canonical);
        FinTaxReceipt original = find(ledger, canonical);
        TaxReceiptMatcher.Result decision = null;
        if (original == null || digest.equals(original.getContentSha256()) && "PENDING_SOURCE".equals(original.getStatus())) {
            if (!configurations.exists(new LambdaQueryWrapper<FinTaxConfiguration>()
                    .eq(FinTaxConfiguration::getTenantId, ledger.getTenantId())
                    .eq(FinTaxConfiguration::getLegalEntityCode, ledger.getLegalEntityCode())
                    .eq(FinTaxConfiguration::getCurrencyCode, canonical.currencyCode())
                    .eq(FinTaxConfiguration::getDirection, canonical.direction())
                    .eq(FinTaxConfiguration::getProviderCode, canonical.providerCode()))) {
                metric("rejected");
                throw new BusinessException(409, "该票据平台或来源方向尚无批准的税务配置");
            }
            decision = matcher.evaluate(ledger.getTenantId(), canonical);
        }
        TaxReceiptMatcher.Result evaluated = decision;
        TaxReceiptDtos.View saved = new TransactionTemplate(transactions).execute(
                status -> store(ledgerScope.lock(ledger), canonical, digest, evaluated));
        metric(saved.status().toLowerCase(Locale.ROOT));
        log.info("外部票据核对已记录: receiptId={}, conflictId={}, status={}",
                saved.id(), saved.conflictId(), saved.status());
        return saved;
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<TaxReceiptDtos.View> page(long page, long size, String status) {
        var ledger = ledgerScope.authorizedLedger();
        var result = receipts.selectPage(new Page<>(page, size), scope(ledger)
                .eq(StringUtils.hasText(status), FinTaxReceipt::getStatus, status)
                .orderByDesc(FinTaxReceipt::getId));
        List<Long> creditIds = result.getRecords().stream().filter(row -> "CREDIT_POSTED".equals(row.getStatus()))
                .map(FinTaxReceipt::getId).toList();
        Map<Long, FinSupplierCredit> credits = creditIds.isEmpty() ? Map.of()
                : supplierCredits.selectList(creditScope(ledger.getTenantId(), ledger.getId())
                        .in(FinSupplierCredit::getId, creditIds)).stream()
                    .collect(Collectors.toMap(FinSupplierCredit::getId, Function.identity()));
        var settlements = settlementsByCredit(ledger.getTenantId(), ledger.getId(), creditIds);
        return new PageResult<>(result.getRecords().stream().map(row -> view(row, credits.get(row.getId()),
                        settlements.getOrDefault(row.getId(), List.of()))).toList(),
                result.getTotal(), result.getSize(), result.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public List<TaxReceiptDtos.View> conflicts(Long receiptId) {
        var ledger = ledgerScope.authorizedLedger();
        if (!receipts.exists(scope(ledger).eq(FinTaxReceipt::getId, receiptId))) {
            throw new BusinessException(404, "票据记录不存在");
        }
        return conflicts.selectList(conflictScope(ledger, receiptId).orderByDesc(FinTaxReceiptConflict::getId)
                        .last("LIMIT 100")).stream().map(this::conflictView).toList();
    }

    private TaxReceiptDtos.View store(FinLedger ledger, TaxReceiptDtos.Import request, String digest,
                                     TaxReceiptMatcher.Result decision) {
        FinTaxReceipt original = find(ledger, request);
        if (original != null && !digest.equals(original.getContentSha256())) {
            return saveConflict(ledger, request, original.getId(), digest);
        }
        if (original != null && (decision == null || !"PENDING_SOURCE".equals(original.getStatus()))) {
            return view(original);
        }
        if (decision == null) {
            throw new BusinessException(409, "原票据状态已变化，请按原内容重试");
        }
        if ("PENDING_CREDIT".equals(decision.status())) {
            decision = originalCreditScope(ledger, request, decision);
        }
        if ("MATCHED".equals(decision.status()) && receipts.exists(scope(ledger)
                .eq(FinTaxReceipt::getProviderCode, request.providerCode())
                .eq(FinTaxReceipt::getExternalReceiptNo, request.externalReceiptNo())
                .eq(FinTaxReceipt::getStatus, "MATCHED"))) {
            decision = new TaxReceiptMatcher.Result("DIFFERENCE", "原票号已有核对通过的版本，需审批更正");
        }
        String actor = ServiceIdentityContext.require().username();
        if (original == null) {
            original = new FinTaxReceipt();
            original.setTenantId(ledger.getTenantId());
            original.setLedgerId(ledger.getId());
            original.setProviderCode(request.providerCode());
            original.setExternalReceiptNo(request.externalReceiptNo());
            original.setReceiptVersion(request.receiptVersion());
            original.setContentJson(json.writeValueAsString(request));
            original.setContentSha256(digest);
            original.setStatus(decision.status());
            original.setReason(decision.reason());
            original.setCreateBy(actor);
            receipts.insert(original);
        } else {
            original.setStatus(decision.status());
            original.setReason(decision.reason());
            receipts.update(null, new LambdaUpdateWrapper<FinTaxReceipt>()
                    .eq(FinTaxReceipt::getTenantId, ledger.getTenantId())
                    .eq(FinTaxReceipt::getLedgerId, ledger.getId())
                    .eq(FinTaxReceipt::getId, original.getId())
                    .set(FinTaxReceipt::getStatus, decision.status())
                    .set(FinTaxReceipt::getReason, decision.reason())
                    .set(FinTaxReceipt::getUpdateTime, LocalDateTime.now())
                    .set(FinTaxReceipt::getUpdateBy, actor));
        }
        return view(original);
    }

    private TaxReceiptMatcher.Result originalCreditScope(FinLedger ledger, TaxReceiptDtos.Import request,
                                                        TaxReceiptMatcher.Result decision) {
        var sources = receipts.selectList(scope(ledger)
                .eq(FinTaxReceipt::getProviderCode, request.providerCode())
                .eq(FinTaxReceipt::getExternalReceiptNo, request.originalReceiptNo())
                .eq(FinTaxReceipt::getStatus, "MATCHED")
                .orderByDesc(FinTaxReceipt::getPostingVoucherId)
                .last("LIMIT 2"));
        if (sources.isEmpty() || sources.size() > 1 && (sources.getFirst().getPostingVoucherId() == null
                || sources.get(1).getPostingVoucherId() != null)) {
            return new TaxReceiptMatcher.Result("PENDING_SOURCE", "待核对通过的原票据");
        }
        var original = json.readValue(sources.getFirst().getContentJson(), TaxReceiptDtos.Import.class);
        if (!"INVOICE".equals(original.kind()) || !original.direction().equals(request.direction())
                || !original.partnerId().equals(request.partnerId())
                || !original.invoiceType().equals(request.invoiceType()) || !original.currencyCode().equals(request.currencyCode())) {
            return new TaxReceiptMatcher.Result("DIFFERENCE", "红字票据的方向、往来方、票种或币种与原票据不一致");
        }
        for (TaxReceiptDtos.Line line : request.lines()) {
            if (original.lines().stream().noneMatch(prior -> prior.sourceOrderId().equals(line.sourceOrderId())
                    && prior.sourceLineId().equals(line.sourceLineId())
                    && prior.taxCode().equals(line.taxCode())
                    && new BigDecimal(prior.quantity()).compareTo(new BigDecimal(line.quantity())) >= 0)) {
                return new TaxReceiptMatcher.Result("DIFFERENCE", "红字票据包含原票据之外的来源行或数量");
            }
        }
        return decision;
    }

    private TaxReceiptDtos.View saveConflict(FinLedger ledger, TaxReceiptDtos.Import request, Long receiptId,
                                              String digest) {
        FinTaxReceiptConflict conflict = conflicts.selectOne(conflictScope(ledger, receiptId)
                .eq(FinTaxReceiptConflict::getContentSha256, digest));
        if (conflict == null) {
            conflict = new FinTaxReceiptConflict();
            conflict.setTenantId(ledger.getTenantId());
            conflict.setReceiptId(receiptId);
            conflict.setContentSha256(digest);
            conflict.setContentJson(json.writeValueAsString(request));
            conflict.setCreateBy(ServiceIdentityContext.require().username());
            conflicts.insert(conflict);
        }
        return conflictView(conflict);
    }

    private FinTaxReceipt find(FinLedger ledger, TaxReceiptDtos.Import request) {
        return receipts.selectOne(scope(ledger).eq(FinTaxReceipt::getProviderCode, request.providerCode())
                .eq(FinTaxReceipt::getExternalReceiptNo, request.externalReceiptNo())
                .eq(FinTaxReceipt::getReceiptVersion, request.receiptVersion()));
    }

    private LambdaQueryWrapper<FinTaxReceipt> scope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinTaxReceipt>().eq(FinTaxReceipt::getTenantId, ledger.getTenantId())
                .eq(FinTaxReceipt::getLedgerId, ledger.getId());
    }

    private LambdaQueryWrapper<FinTaxReceiptConflict> conflictScope(FinLedger ledger, Long receiptId) {
        return new LambdaQueryWrapper<FinTaxReceiptConflict>()
                .eq(FinTaxReceiptConflict::getTenantId, ledger.getTenantId())
                .eq(FinTaxReceiptConflict::getReceiptId, receiptId);
    }

    private TaxReceiptDtos.View view(FinTaxReceipt row) {
        FinSupplierCredit credit = "CREDIT_POSTED".equals(row.getStatus())
                ? supplierCredits.selectOne(creditScope(row.getTenantId(), row.getLedgerId())
                        .eq(FinSupplierCredit::getId, row.getId())) : null;
        var settlements = credit == null ? List.<FinSupplierCreditSettlement>of() :
                settlementsByCredit(row.getTenantId(), row.getLedgerId(), List.of(row.getId()))
                        .getOrDefault(row.getId(), List.of());
        return view(row, credit, settlements);
    }

    private TaxReceiptDtos.View view(FinTaxReceipt row, FinSupplierCredit credit,
                                     List<FinSupplierCreditSettlement> settlements) {
        return new TaxReceiptDtos.View(row.getId(), null, row.getStatus(), row.getReason(), row.getContentSha256(),
                json.readValue(row.getContentJson(), TaxReceiptDtos.Import.class),
                TaxReceiptPostingServiceImpl.postingView(row), row.getPostingFailure(), creditView(credit, settlements));
    }

    private TaxReceiptDtos.SupplierCredit creditView(FinSupplierCredit credit,
                                                     List<FinSupplierCreditSettlement> settlements) {
        if (credit == null) {
            return null;
        }
        var applied = credit.getApAppliedAmount() == null ? credit.getGrossAmount() : credit.getApAppliedAmount();
        TaxReceiptDtos.CreditRecovery recovery = null;
        if (credit.getRecoveryMethod() != null) {
            var payments = json.readValue(credit.getRecoveryPaymentRefs(),
                    new TypeReference<List<TaxReceiptDtos.OriginalPayment>>() { });
            var amount = credit.getGrossAmount().subtract(applied);
            var settled = settlements.stream().map(FinSupplierCreditSettlement::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            var outstanding = amount.subtract(settled);
            String status = outstanding.signum() == 0 ? "SETTLED" : (settled.signum() == 0 ? "PENDING" : "PARTIAL");
            recovery = new TaxReceiptDtos.CreditRecovery(credit.getRecoveryMethod(), status,
                    credit.getRecoveryAccountCode(), credit.getRecoveryApprovalRef(),
                    amount.toPlainString(), payments, outstanding.toPlainString(),
                    settlements.stream().map(SupplierCreditSettlementServiceImpl::view).toList());
        }
        return new TaxReceiptDtos.SupplierCredit(credit.getInvoiceId(), credit.getOriginalReceiptId(),
                credit.getInventoryMovementId(), credit.getTaxTreatment(), applied.toPlainString(), recovery);
    }

    private TaxReceiptDtos.View conflictView(FinTaxReceiptConflict row) {
        return new TaxReceiptDtos.View(row.getReceiptId(), row.getId(), "DIFFERENCE", CONFLICT,
                row.getContentSha256(), json.readValue(row.getContentJson(), TaxReceiptDtos.Import.class), null, null, null);
    }

    private LambdaQueryWrapper<FinSupplierCredit> creditScope(Long tenantId, Long ledgerId) {
        return new LambdaQueryWrapper<FinSupplierCredit>().eq(FinSupplierCredit::getTenantId, tenantId)
                .eq(FinSupplierCredit::getLedgerId, ledgerId);
    }

    private Map<Long, List<FinSupplierCreditSettlement>> settlementsByCredit(Long tenantId, Long ledgerId,
                                                                              List<Long> creditIds) {
        if (creditIds.isEmpty()) {
            return Map.of();
        }
        return creditSettlements.selectList(new LambdaQueryWrapper<FinSupplierCreditSettlement>()
                        .eq(FinSupplierCreditSettlement::getTenantId, tenantId)
                        .eq(FinSupplierCreditSettlement::getLedgerId, ledgerId)
                        .in(FinSupplierCreditSettlement::getCreditId, creditIds)
                        .orderByAsc(FinSupplierCreditSettlement::getBusinessDate, FinSupplierCreditSettlement::getId))
                .stream().collect(Collectors.groupingBy(FinSupplierCreditSettlement::getCreditId));
    }

    private TaxReceiptDtos.Import normalized(TaxReceiptDtos.Import request) {
        boolean credit = "CREDIT".equals(request.kind());
        String originalNo = StringUtils.hasText(request.originalReceiptNo()) ? request.originalReceiptNo().trim() : null;
        String returnAction = StringUtils.hasText(request.returnActionId()) ? request.returnActionId().trim() : null;
        if (credit && (originalNo == null || returnAction == null || originalNo.equals(request.externalReceiptNo().trim()))
                || !credit && (originalNo != null || returnAction != null)) {
            throw new BusinessException(400, "红字票据需要独立票号以及原票号和退货动作引用");
        }
        Set<Long> sourceLines = new HashSet<>();
        var lines = request.lines().stream().map(line -> {
            BigDecimal quantity = new BigDecimal(line.quantity());
            if (!sourceLines.add(line.sourceLineId()) || quantity.signum() <= 0) {
                throw new BusinessException(400, "票据来源行须唯一，数量须为正");
            }
            return new TaxReceiptDtos.Line(line.sourceOrderId(), line.sourceLineId(),
                    quantity.stripTrailingZeros().toPlainString(), line.taxCode().trim(),
                    money(line.netAmount(), credit), money(line.taxAmount(), credit), money(line.grossAmount(), credit));
        }).sorted(Comparator.comparing(TaxReceiptDtos.Line::sourceOrderId)
                .thenComparing(TaxReceiptDtos.Line::sourceLineId)).toList();
        return new TaxReceiptDtos.Import(request.legalEntityCode(), request.currencyCode(), request.direction(),
                request.kind(), request.providerCode().trim(), request.externalReceiptNo().trim(),
                request.receiptVersion().trim(), request.invoiceType().trim(), request.invoiceDate(),
                request.partnerId(), originalNo, returnAction, request.originalEvidenceRef().trim(),
                request.originalSha256().toLowerCase(Locale.ROOT), money(request.netAmount(), credit),
                money(request.taxAmount(), credit), money(request.grossAmount(), credit), lines);
    }

    private String money(String text, boolean credit) {
        BigDecimal value = new BigDecimal(text).setScale(2);
        if (credit ? value.signum() > 0 : value.signum() < 0) {
            throw new BusinessException(400, "票据金额符号与正向或红字类型不一致");
        }
        return value.toPlainString();
    }

    private String digest(TaxReceiptDtos.Import request) {
        var fields = (tools.jackson.databind.node.ObjectNode) json.valueToTree(request);
        fields.remove("originalEvidenceRef");
        return sha256(json.writeValueAsString(fields));
    }

    static String sha256(String value) {
        try {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private void metric(String result) {
        Metrics.counter("omni.finance.tax.receipt", "result", result).increment();
    }
}
