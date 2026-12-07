package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinSupplierCredit;
import com.omni.finance.entity.FinSupplierInvoice;
import com.omni.finance.entity.FinTaxReceipt;
import com.omni.finance.mapper.FinArInvoiceMapper;
import com.omni.finance.mapper.FinSupplierCreditMapper;
import com.omni.finance.mapper.FinSupplierInvoiceMapper;
import com.omni.finance.mapper.FinTaxReceiptMapper;
import com.omni.finance.service.ArService;
import com.omni.finance.service.InventoryFinanceService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.SupplierInvoiceService;
import com.omni.finance.service.TaxInvoiceAllocation;
import com.omni.finance.service.TaxPostingRuleService;
import com.omni.finance.service.TaxReceiptPostingService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 票据、总账、分录与实际子账在同一 Finance 本地事务落地。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaxReceiptPostingServiceImpl implements TaxReceiptPostingService {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TaxLedgerScope ledgerScope;
    private final FinTaxReceiptMapper receipts;
    private final FinSupplierCreditMapper credits;
    private final FinSupplierInvoiceMapper apInvoices;
    private final FinArInvoiceMapper arInvoices;
    private final SupplierInvoiceService supplierInvoices;
    private final ArService ar;
    private final InventoryFinanceService inventoryFinance;
    private final LedgerPostingService ledgerPosting;
    private final TaxPostingRuleService rules;
    private final TaxReceiptMatcher matcher;
    private final PlatformTransactionManager transactions;
    private final ObjectMapper json;

    /** {@inheritDoc} */
    @Override
    public TaxReceiptDtos.Posted post(Long id, TaxReceiptDtos.Post command) {
        FinLedger authorized = ledgerScope.authorizedLedger();
        var transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            Outcome result = transaction.execute(status -> post(ledgerScope.lock(authorized), id, command));
            metric(result.reused() ? "reused" : result.credit() ? "credit_posted" : "posted");
            if (!result.reused() && command.creditRecovery() != null) {
                metric("recovery_pending");
            }
            log.info("外部票据过账已确认 receiptId={}, voucherId={}, reused={}", id, result.posted().voucherId(), result.reused());
            return result.posted();
        } catch (DuplicateKeyException exception) {
            var rejection = new BusinessException(409, "原票据子账或业务键冲突，请核对已提交的账单");
            recordFailure(authorized, id, command, rejection);
            throw rejection;
        } catch (BusinessException exception) {
            recordFailure(authorized, id, command, exception);
            throw exception;
        }
    }

    private Outcome post(FinLedger ledger, Long id, TaxReceiptDtos.Post command) {
        FinTaxReceipt row = receipts.selectOne(receiptScope(ledger).eq(FinTaxReceipt::getId, id).last("FOR UPDATE"));
        if (row == null) {
            throw new BusinessException(404, "当前账簿没有该票据");
        }
        if (!row.getContentSha256().equals(command.contentSha256())) {
            throw new BusinessException(409, "回执摘要不符，请重新核对原版本");
        }
        String evidence = command.evidenceRef().strip();
        boolean credit = "PENDING_CREDIT".equals(row.getStatus()) || "CREDIT_POSTED".equals(row.getStatus());
        if (credit ? !SupplierReturnCreditPosting.UNCLAIMED_INPUT_VAT.equals(command.creditTaxTreatment())
                : command.creditTaxTreatment() != null || command.creditRecovery() != null) {
            throw new BusinessException(409, "采购红字须按批准证据确认原税额尚未用于申报抵扣");
        }
        if (row.getPostingVoucherId() != null) {
            if (!evidence.equals(row.getPostingEvidenceRef())) {
                throw new BusinessException(409, "此票据已过账，涉税依据须沿原凭证更正流程处理");
            }
            if (credit) {
                validateRecoveryReplay(ledger, id, command.creditRecovery());
            }
            return new Outcome(postingView(row), true, credit);
        }
        if (!credit && !"MATCHED".equals(row.getStatus())) {
            throw new BusinessException(409, "只有核对通过的正向回执可确认应收应付");
        }
        TaxReceiptDtos.Import receipt = json.readValue(row.getContentJson(), TaxReceiptDtos.Import.class);
        if (!ledger.getLegalEntityCode().equals(receipt.legalEntityCode())
                || !ledger.getBaseCurrency().equals(receipt.currencyCode())) {
            throw new BusinessException(409, "外部回执的类型、法人或币种不能用于当前账簿过账");
        }
        boolean purchase = "PURCHASE".equals(receipt.direction());
        String actor = ServiceIdentityContext.require().username();
        if (credit) {
            if (!"CREDIT".equals(receipt.kind()) || !purchase) {
                throw new BusinessException(409, "此贷项入口仅用于实际确认的采购退货红字");
            }
            var posted = inventoryFinance.postSupplierReturnCredit(ledger, row, receipt, command.creditRecovery());
            return savePosting(ledger, id, posted.voucher(), posted.approvalRef(), evidence, actor, true);
        }
        if (!"INVOICE".equals(receipt.kind())) {
            throw new BusinessException(409, "外部回执类型不能用于正向票据过账");
        }
        var rule = rules.effective(ledger, receipt.providerCode(), receipt.invoiceDate(), purchase);
        TaxReceiptMatcher.Result source = matcher.evaluate(ledger.getTenantId(), receipt);
        if (!"MATCHED".equals(source.status())) {
            throw new BusinessException(409, source.reason());
        }
        var orders = receipt.lines().stream().collect(Collectors.groupingBy(TaxReceiptDtos.Line::sourceOrderId,
                TreeMap::new, Collectors.toList()));
        for (var entry : orders.entrySet()) {
            var allocation = new TaxInvoiceAllocation(id, receipt, entry.getKey(), entry.getValue(), actor);
            if (purchase) {
                supplierInvoices.recordTaxInvoice(ledger, allocation);
            } else {
                ar.recordTaxInvoice(ledger, allocation);
            }
        }
        LedgerDtos.VoucherView voucher = ledgerPosting.postTaxInvoice(ledger.getTenantId(),
                voucherRequest(ledger, receipt, id, rule.accountCode(), purchase), rule.version());
        linkInvoices(ledger, id, voucher.getId(), orders.size(), purchase);
        return savePosting(ledger, id, voucher, rule.approvalRef(), evidence, actor, false);
    }

    private void validateRecoveryReplay(FinLedger ledger, Long id, TaxReceiptDtos.CreditRecoveryDecision decision) {
        FinSupplierCredit original = credits.selectOne(new LambdaQueryWrapper<FinSupplierCredit>()
                .eq(FinSupplierCredit::getTenantId, ledger.getTenantId()).eq(FinSupplierCredit::getLedgerId, ledger.getId())
                .eq(FinSupplierCredit::getId, id));
        if (original == null || (decision == null ? original.getRecoveryMethod() != null
                : !decision.method().equals(original.getRecoveryMethod())
                    || !decision.accountCode().strip().equalsIgnoreCase(original.getRecoveryAccountCode())
                    || !decision.approvalRef().strip().equals(original.getRecoveryApprovalRef()))) {
            throw new BusinessException(409, "已入账贷项的已付款处置有固定依据，请核对原凭证");
        }
    }

    private Outcome savePosting(FinLedger ledger, Long id, LedgerDtos.VoucherView voucher, String approvalRef,
                                String evidence, String actor, boolean credit) {
        LocalDateTime postedAt = LocalDateTime.now().withNano(0);
        int changed = receipts.update(null, new LambdaUpdateWrapper<FinTaxReceipt>()
                .eq(FinTaxReceipt::getTenantId, ledger.getTenantId()).eq(FinTaxReceipt::getLedgerId, ledger.getId())
                .eq(FinTaxReceipt::getId, id).isNull(FinTaxReceipt::getPostingVoucherId)
                .set(FinTaxReceipt::getPostingVoucherId, voucher.getId())
                .set(FinTaxReceipt::getPostingRuleVersion, voucher.getRuleVersion())
                .set(FinTaxReceipt::getPostingApprovalRef, approvalRef)
                .set(FinTaxReceipt::getPostingEvidenceRef, evidence)
                .set(FinTaxReceipt::getPostingOperator, actor).set(FinTaxReceipt::getPostedAt, postedAt)
                .set(credit, FinTaxReceipt::getStatus, "CREDIT_POSTED").set(credit, FinTaxReceipt::getReason, null)
                .set(FinTaxReceipt::getPostingFailure, null));
        if (changed != 1) {
            throw new BusinessException(409, "票据的凭证关联已变化");
        }
        return new Outcome(new TaxReceiptDtos.Posted(voucher.getId(), voucher.getRuleVersion(), approvalRef,
                evidence, actor, postedAt.format(DATE_TIME)), false, credit);
    }

    private void linkInvoices(FinLedger ledger, Long receiptId, Long voucherId, int expected, boolean purchase) {
        int rows = purchase
                ? apInvoices.update(null, new LambdaUpdateWrapper<FinSupplierInvoice>()
                        .eq(FinSupplierInvoice::getTenantId, ledger.getTenantId())
                        .eq(FinSupplierInvoice::getLedgerId, ledger.getId())
                        .eq(FinSupplierInvoice::getTaxReceiptId, receiptId).isNull(FinSupplierInvoice::getVoucherId)
                        .set(FinSupplierInvoice::getVoucherId, voucherId))
                : arInvoices.update(null, new LambdaUpdateWrapper<FinArInvoice>()
                        .eq(FinArInvoice::getTenantId, ledger.getTenantId())
                        .eq(FinArInvoice::getLedgerId, ledger.getId())
                        .eq(FinArInvoice::getTaxReceiptId, receiptId).isNull(FinArInvoice::getVoucherId)
                        .set(FinArInvoice::getVoucherId, voucherId));
        if (rows != expected) {
            throw new BusinessException(409, "含税往来子账与凭证关联数量不一致");
        }
    }

    private LedgerDtos.PostingRequest voucherRequest(FinLedger ledger, TaxReceiptDtos.Import receipt, Long id,
                                                     String taxAccount, boolean purchase) {
        BigDecimal net = new BigDecimal(receipt.netAmount());
        BigDecimal tax = new BigDecimal(receipt.taxAmount());
        BigDecimal gross = new BigDecimal(receipt.grossAmount());
        var request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(ledger.getLegalEntityCode());
        request.setCurrencyCode(ledger.getBaseCurrency());
        request.setBusinessDate(receipt.invoiceDate());
        request.setSourceDomain(LedgerPostingService.TAX_RECEIPT);
        request.setSourceActionId(id.toString());
        request.setPostingType(purchase ? LedgerPostingService.TAX_PURCHASE_INVOICE : LedgerPostingService.TAX_SALES_INVOICE);
        request.setMemo(purchase ? "采购外部票据 " + id : "销售外部票据 " + id);
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        lines.add(postingLine(purchase ? "2202.01" : "1122", purchase ? net : gross, true, id));
        if (tax.signum() > 0) {
            lines.add(postingLine(taxAccount, tax, purchase, id));
        }
        lines.add(postingLine(purchase ? "2202" : "6001", purchase ? gross : net, false, id));
        request.setLines(lines);
        return request;
    }

    private static LedgerDtos.PostingLine postingLine(String account, BigDecimal amount, boolean debit, Long receiptId) {
        var line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        line.setSourceDocumentId(receiptId.toString());
        if (debit) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        return line;
    }

    private void recordFailure(FinLedger ledger, Long id, TaxReceiptDtos.Post command, BusinessException exception) {
        metric("rejected");
        log.warn("外部票据过账未生效 receiptId={}, code={}", id, exception.getCode());
        String reason = exception.getMessage();
        receipts.update(null, new LambdaUpdateWrapper<FinTaxReceipt>()
                .eq(FinTaxReceipt::getTenantId, ledger.getTenantId()).eq(FinTaxReceipt::getLedgerId, ledger.getId())
                .eq(FinTaxReceipt::getId, id).eq(FinTaxReceipt::getContentSha256, command.contentSha256())
                .in(FinTaxReceipt::getStatus, "MATCHED", "PENDING_CREDIT").isNull(FinTaxReceipt::getPostingVoucherId)
                .set(FinTaxReceipt::getPostingFailure, reason.substring(0, Math.min(reason.length(), 500))));
    }

    private LambdaQueryWrapper<FinTaxReceipt> receiptScope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinTaxReceipt>().eq(FinTaxReceipt::getTenantId, ledger.getTenantId())
                .eq(FinTaxReceipt::getLedgerId, ledger.getId());
    }

    static TaxReceiptDtos.Posted postingView(FinTaxReceipt row) {
        return row.getPostingVoucherId() == null ? null : new TaxReceiptDtos.Posted(row.getPostingVoucherId(),
                row.getPostingRuleVersion(), row.getPostingApprovalRef(), row.getPostingEvidenceRef(),
                row.getPostingOperator(), row.getPostedAt().format(DATE_TIME));
    }

    private static void metric(String result) {
        Metrics.counter("omni.finance.tax.posting", "result", result).increment();
    }

    private record Outcome(TaxReceiptDtos.Posted posted, boolean reused, boolean credit) {
    }
}
