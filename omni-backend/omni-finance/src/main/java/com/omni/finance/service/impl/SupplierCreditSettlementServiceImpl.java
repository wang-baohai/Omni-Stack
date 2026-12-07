package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinApBalance;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinSupplierCredit;
import com.omni.finance.entity.FinSupplierCreditSettlement;
import com.omni.finance.entity.FinSupplierInvoice;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinSupplierCreditMapper;
import com.omni.finance.mapper.FinSupplierCreditSettlementMapper;
import com.omni.finance.mapper.FinSupplierInvoiceMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.BankReconciliationService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.SupplierCreditSettlementService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** 同一账簿内核销待收、生成凭证并更新对应的银行或应付事实。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierCreditSettlementServiceImpl implements SupplierCreditSettlementService {
    private final TaxLedgerScope ledgerScope;
    private final FinSupplierCreditMapper credits;
    private final FinSupplierCreditSettlementMapper settlements;
    private final FinSupplierInvoiceMapper invoices;
    private final FinApBalanceMapper payables;
    private final FinVoucherMapper vouchers;
    private final BankReconciliationService bank;
    private final LedgerPostingService ledgerPosting;
    private final PlatformTransactionManager transactions;

    /** {@inheritDoc} */
    @Override
    public TaxReceiptDtos.CreditSettlement refund(Long creditId, TaxReceiptDtos.RefundSettlement command) {
        return settle(creditId, new Confirmation("REFUND", command.actionId(), command.evidenceRef().strip(),
                command.bankLineId(), null, null, null));
    }

    /** {@inheritDoc} */
    @Override
    public TaxReceiptDtos.CreditSettlement offset(Long creditId, TaxReceiptDtos.OffsetSettlement command) {
        return settle(creditId, new Confirmation("OFFSET", command.actionId(), command.evidenceRef().strip(),
                null, command.invoiceId(), new BigDecimal(command.amount()).setScale(2), command.businessDate()));
    }

    private TaxReceiptDtos.CreditSettlement settle(Long creditId, Confirmation request) {
        FinLedger authorized = ledgerScope.authorizedLedger();
        try {
            SettlementResult result = new TransactionTemplate(transactions).execute(status ->
                    confirm(ledgerScope.lock(authorized), creditId, request));
            Metrics.counter("omni.finance.tax.posting", "result", result.metric()).increment();
            return view(result.row());
        } catch (BusinessException exception) {
            Metrics.counter("omni.finance.tax.posting", "result", "settlement_rejected").increment();
            log.warn("供应商贷项结算未生效 creditId={}, method={}, code={}", creditId, request.method(), exception.getCode());
            throw exception;
        }
    }

    private SettlementResult confirm(FinLedger ledger, Long creditId, Confirmation request) {
        FinSupplierCreditSettlement prior = settlements.selectOne(settlementScope(ledger)
                .eq(FinSupplierCreditSettlement::getActionId, request.actionId()));
        if (prior != null) {
            final boolean sameSource = Objects.equals(prior.getBankLineId(), request.bankLineId())
                    && Objects.equals(prior.getOffsetInvoiceId(), request.invoiceId());
            final boolean sameOffset = !"OFFSET".equals(request.method()) || (prior.getAmount().compareTo(request.amount()) == 0
                    && prior.getBusinessDate().equals(request.date()));
            if (!prior.getCreditId().equals(creditId) || !prior.getMethod().equals(request.method()) || !sameSource
                    || !sameOffset || !prior.getEvidenceRef().equals(request.evidenceRef())) {
                throw new BusinessException(409, "结算动作号已用于其他范围、金额或批准依据");
            }
            return new SettlementResult(prior, "settlement_reused");
        }

        FinSupplierCredit credit = credits.selectOne(new LambdaQueryWrapper<FinSupplierCredit>()
                .eq(FinSupplierCredit::getTenantId, ledger.getTenantId()).eq(FinSupplierCredit::getLedgerId, ledger.getId())
                .eq(FinSupplierCredit::getId, creditId));
        if (credit == null || !request.method().equals(credit.getRecoveryMethod())) {
            throw new BusinessException(409, "当前账簿缺少此处置方式的供应商待收贷项");
        }
        var bankLine = request.bankLineId() == null ? null : bank.lockSupplierRefundLine(ledger, request.bankLineId());
        LocalDate date = bankLine == null ? request.date() : bankLine.getTxnDate();
        BigDecimal amount = bankLine == null ? request.amount() : bankLine.getAmount();
        if (date.isAfter(LocalDate.now()) || date.isBefore(requireVoucher(ledger, credit.getVoucherId()).getVoucherDate())) {
            throw new BusinessException(409, "结算日期须为贷项入账日至今天之间的实际日期");
        }
        BigDecimal used = settlements.selectList(settlementScope(ledger)
                        .eq(FinSupplierCreditSettlement::getCreditId, creditId)).stream()
                .map(FinSupplierCreditSettlement::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (amount.signum() <= 0 || used.add(amount).compareTo(credit.getGrossAmount().subtract(credit.getApAppliedAmount())) > 0) {
            throw new BusinessException(409, "结算金额须为正且不得超过尚未结算的贷项待收");
        }

        FinApBalance target = bankLine == null ? applyOffset(ledger, credit, request.invoiceId(), date, amount) : null;
        String debitAccount = bankLine == null ? "2202" : bankLine.getAccountCode();
        var posting = voucher(ledger, credit, request.actionId(), date, amount, debitAccount,
                bankLine == null ? LedgerPostingService.SUPPLIER_OFFSET : LedgerPostingService.SUPPLIER_REFUND,
                bankLine == null ? target.getInvoiceId() : bankLine.getId());
        Long voucherId = ledgerPosting.postSupplierCreditSettlement(ledger.getTenantId(), posting).getId();
        var row = new FinSupplierCreditSettlement();
        row.setTenantId(ledger.getTenantId());
        row.setLedgerId(ledger.getId());
        row.setCreditId(creditId);
        row.setActionId(request.actionId());
        row.setMethod(request.method());
        row.setEvidenceRef(request.evidenceRef());
        row.setAmount(amount);
        row.setBusinessDate(date);
        row.setBankLineId(request.bankLineId());
        row.setOffsetInvoiceId(request.invoiceId());
        row.setOffsetApBalanceId(target == null ? null : target.getId());
        row.setVoucherId(voucherId);
        row.setCreateBy(ServiceIdentityContext.require().username());
        settlements.insert(row);
        if (bankLine != null) {
            bank.matchSupplierRefund(bankLine, row.getId(), request.actionId());
        }
        return new SettlementResult(row, bankLine == null ? "recovery_offset" : "recovery_refund");
    }

    private FinApBalance applyOffset(FinLedger ledger, FinSupplierCredit credit, Long invoiceId, LocalDate date,
                                    BigDecimal amount) {
        FinSupplierInvoice original = invoices.selectOne(invoiceScope(ledger).eq(FinSupplierInvoice::getId, credit.getInvoiceId()));
        FinSupplierInvoice invoice = original == null ? null : invoices.selectOne(invoiceScope(ledger)
                .eq(FinSupplierInvoice::getId, invoiceId).eq(FinSupplierInvoice::getSupplierId, original.getSupplierId()));
        if (invoice == null || credit.getInvoiceId().equals(invoiceId)
                || date.isBefore(requireVoucher(ledger, invoice.getVoucherId()).getVoucherDate())) {
            throw new BusinessException(409, "抵扣须指向同账簿、币种、供应商且已入账的另一张账单");
        }
        FinApBalance target = payables.selectForUpdateByInvoice(ledger.getTenantId(), invoiceId);
        if (target == null || target.getDeleted() != 0 || !ledger.getId().equals(target.getLedgerId())
                || !invoice.getSupplierId().equals(target.getSupplierId()) || !invoice.getCurrencyCode().equals(target.getCurrencyCode())
                || !"OPEN".equals(target.getStatus()) || target.getOutstandingAmount().compareTo(amount) < 0
                || target.getOriginalAmount().subtract(target.getPaidAmount()).subtract(target.getCreditedAmount())
                    .compareTo(target.getOutstandingAmount()) != 0) {
            throw new BusinessException(409, "目标账单缺少足额未清应付，或子账与原单不符");
        }
        target.setCreditedAmount(target.getCreditedAmount().add(amount));
        target.setOutstandingAmount(target.getOutstandingAmount().subtract(amount));
        target.setStatus(target.getOutstandingAmount().signum() == 0 ? "PAID" : "OPEN");
        if (payables.updateById(target) != 1) {
            throw new BusinessException(409, "目标应付已更新，请核对后按原动作重试");
        }
        return target;
    }

    private LambdaQueryWrapper<FinSupplierInvoice> invoiceScope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinSupplierInvoice>()
                .eq(FinSupplierInvoice::getTenantId, ledger.getTenantId()).eq(FinSupplierInvoice::getLedgerId, ledger.getId())
                .eq(FinSupplierInvoice::getCurrencyCode, ledger.getBaseCurrency())
                .eq(FinSupplierInvoice::getLegalEntityCode, ledger.getLegalEntityCode())
                .eq(FinSupplierInvoice::getStatus, "MATCHED").isNotNull(FinSupplierInvoice::getVoucherId);
    }

    private FinVoucher requireVoucher(FinLedger ledger, Long id) {
        FinVoucher voucher = vouchers.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, ledger.getTenantId()).eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getCurrencyCode, ledger.getBaseCurrency()).eq(FinVoucher::getId, id)
                .eq(FinVoucher::getStatus, "POSTED"));
        if (voucher == null) {
            throw new BusinessException(409, "缺少同账簿同币种的有效原凭证");
        }
        return voucher;
    }

    private static LedgerDtos.PostingRequest voucher(FinLedger ledger, FinSupplierCredit credit, String actionId,
            LocalDate date, BigDecimal amount, String debitAccount, String postingType, Long sourceId) {
        var request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(ledger.getLegalEntityCode());
        request.setCurrencyCode(ledger.getBaseCurrency());
        request.setSourceDomain(LedgerPostingService.SUPPLIER_CREDIT_SETTLEMENT);
        request.setSourceActionId(actionId);
        request.setPostingType(postingType);
        request.setBusinessDate(date);
        request.setMemo("供应商贷项结算 " + credit.getId());
        var debit = new LedgerDtos.PostingLine();
        debit.setAccountCode(debitAccount);
        debit.setDebit(amount);
        debit.setSourceDocumentId(sourceId.toString());
        var recovery = new LedgerDtos.PostingLine();
        recovery.setAccountCode(credit.getRecoveryAccountCode());
        recovery.setCredit(amount);
        recovery.setSourceDocumentId(credit.getId().toString());
        request.setLines(List.of(debit, recovery));
        return request;
    }

    private LambdaQueryWrapper<FinSupplierCreditSettlement> settlementScope(FinLedger ledger) {
        return new LambdaQueryWrapper<FinSupplierCreditSettlement>()
                .eq(FinSupplierCreditSettlement::getTenantId, ledger.getTenantId())
                .eq(FinSupplierCreditSettlement::getLedgerId, ledger.getId());
    }

    static TaxReceiptDtos.CreditSettlement view(FinSupplierCreditSettlement row) {
        return new TaxReceiptDtos.CreditSettlement(row.getId(), row.getMethod(), row.getAmount().toPlainString(),
                row.getBusinessDate().toString(), row.getActionId(), row.getEvidenceRef(), row.getVoucherId(),
                row.getBankLineId(), row.getOffsetInvoiceId());
    }

    private record Confirmation(String method, String actionId, String evidenceRef, Long bankLineId, Long invoiceId,
                                BigDecimal amount, LocalDate date) {
    }

    private record SettlementResult(FinSupplierCreditSettlement row, String metric) {
    }
}
