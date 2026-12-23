package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.MultiLedgerDtos;
import com.omni.finance.dto.OpeningClosingDtos;
import com.omni.finance.entity.FinAccount;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinArInvoiceLine;
import com.omni.finance.entity.FinExchangeRate;
import com.omni.finance.entity.FinIntercompanyLink;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinReceiptAllocation;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.entity.FinVoucherLine;
import com.omni.finance.mapper.FinAccountMapper;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinArInvoiceLineMapper;
import com.omni.finance.mapper.FinArInvoiceMapper;
import com.omni.finance.mapper.FinExchangeRateMapper;
import com.omni.finance.mapper.FinIntercompanyLinkMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinReceiptAllocationMapper;
import com.omni.finance.mapper.FinReceiptMapper;
import com.omni.finance.mapper.FinVoucherLineMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.CreditControlService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.MultiLedgerService;
import com.omni.finance.service.PartnerExchangeRateService;
import com.omni.finance.service.support.PartnerMasterGuard;
import com.omni.finance.service.support.PaymentTermResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多法人账簿、外币核算与内部往来实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class MultiLedgerServiceImpl implements MultiLedgerService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String DEFAULT_LEDGER = "LEDGER-PILOT-01";

    private final FinLedgerMapper ledgerMapper;
    private final FinAccountMapper accountMapper;
    private final FinVoucherMapper voucherMapper;
    private final FinVoucherLineMapper lineMapper;
    private final FinExchangeRateMapper rateMapper;
    private final FinIntercompanyLinkMapper linkMapper;
    private final FinArInvoiceMapper arInvoiceMapper;
    private final FinArInvoiceLineMapper arLineMapper;
    private final FinArBalanceMapper arBalanceMapper;
    private final FinReceiptMapper receiptMapper;
    private final FinReceiptAllocationMapper allocationMapper;
    private final LedgerPostingService ledgerPostingService;
    private final PartnerMasterGuard partnerMasterGuard;
    private final PaymentTermResolver paymentTermResolver;
    private final PartnerExchangeRateService partnerExchangeRateService;
    private final CreditControlService creditControlService;

    /** {@inheritDoc} */
    @Override
    public List<MultiLedgerDtos.BookView> books(Long tenantId) {
        return ledgerMapper.selectList(new LambdaQueryWrapper<FinLedger>()
                        .eq(FinLedger::getTenantId, tenantId)
                        .eq(FinLedger::getStatus, 1)
                        .orderByAsc(FinLedger::getLedgerCode))
                .stream().map(this::bookView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MultiLedgerDtos.RateView saveRate(Long tenantId, MultiLedgerDtos.RateCmd command) {
        FinLedger ledger = requireLedger(tenantId, command.getLedgerCode());
        if (command.getFromCurrency().equals(command.getToCurrency())) {
            throw new BusinessException(409, "来源币种与目标币种不能相同");
        }
        FinExchangeRate existing = rateMapper.selectOne(new LambdaQueryWrapper<FinExchangeRate>()
                .eq(FinExchangeRate::getTenantId, tenantId)
                .eq(FinExchangeRate::getLedgerId, ledger.getId())
                .eq(FinExchangeRate::getFromCurrency, command.getFromCurrency())
                .eq(FinExchangeRate::getToCurrency, command.getToCurrency())
                .eq(FinExchangeRate::getRateDate, command.getRateDate())
                .last("LIMIT 1"));
        if (existing != null) {
            if (existing.getRateValue().compareTo(command.getRateValue()) != 0) {
                throw new BusinessException(409, "同一币种日期已存在不同汇率快照");
            }
            return rateView(existing, ledger.getLedgerCode());
        }
        FinExchangeRate rate = new FinExchangeRate();
        rate.setTenantId(tenantId);
        rate.setLedgerId(ledger.getId());
        rate.setFromCurrency(command.getFromCurrency());
        rate.setToCurrency(command.getToCurrency());
        rate.setRateDate(command.getRateDate());
        rate.setRateValue(command.getRateValue().setScale(6, RoundingMode.HALF_UP));
        rate.setVersion(0);
        rate.setDeleted(0);
        rate.setCreateBy("finance");
        rate.setUpdateBy("finance");
        rateMapper.insert(rate);
        return rateView(rate, ledger.getLedgerCode());
    }

    /** {@inheritDoc} */
    @Override
    public List<MultiLedgerDtos.RateView> rates(Long tenantId, String ledgerCode) {
        FinLedger ledger = requireLedger(tenantId, ledgerCode);
        return rateMapper.selectList(new LambdaQueryWrapper<FinExchangeRate>()
                        .eq(FinExchangeRate::getTenantId, tenantId)
                        .eq(FinExchangeRate::getLedgerId, ledger.getId())
                        .orderByAsc(FinExchangeRate::getRateDate)
                        .orderByAsc(FinExchangeRate::getFromCurrency))
                .stream().map(rate -> rateView(rate, ledger.getLedgerCode())).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MultiLedgerDtos.BookView openBook(
            Long tenantId, MultiLedgerDtos.BookOpeningCmd command) {
        FinLedger ledger = requireLedger(tenantId, command.getLedgerCode());
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("OPENING");
        posting.setSourceActionId(command.getBatchKey());
        posting.setPostingType("OPENING_BALANCE");
        posting.setBusinessDate(command.getOpeningDate());
        posting.setCurrencyCode(ledger.getBaseCurrency());
        posting.setMemo(command.getMemo());
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        for (MultiLedgerDtos.BookLine source : command.getLines()) {
            LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
            line.setAccountCode(source.getAccountCode());
            line.setDebit(source.getDebit());
            line.setCredit(source.getCredit());
            line.setSourceDocumentId(command.getBatchKey());
            lines.add(line);
        }
        posting.setLines(lines);
        ledgerPostingService.post(tenantId, posting);
        return bookView(ledger);
    }

    /** {@inheritDoc} */
    @Override
    public OpeningClosingDtos.TrialBalanceView trial(
            Long tenantId, String ledgerCode, String periodCode) {
        FinLedger ledger = requireLedger(tenantId, ledgerCode);
        List<FinVoucher> vouchers = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getPeriodCode, periodCode)
                .eq(FinVoucher::getStatus, "POSTED"));
        Map<Long, FinVoucher> byId = new LinkedHashMap<>();
        for (FinVoucher voucher : vouchers) {
            byId.put(voucher.getId(), voucher);
        }
        Map<String, FinAccount> accounts = new LinkedHashMap<>();
        for (FinAccount account : accountMapper.selectList(new LambdaQueryWrapper<FinAccount>()
                .eq(FinAccount::getTenantId, tenantId)
                .eq(FinAccount::getLedgerId, ledger.getId()))) {
            accounts.put(account.getAccountCode(), account);
        }
        Map<String, BigDecimal[]> totals = new LinkedHashMap<>();
        if (!byId.isEmpty()) {
            for (FinVoucherLine line : lineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                    .eq(FinVoucherLine::getTenantId, tenantId)
                    .in(FinVoucherLine::getVoucherId, byId.keySet()))) {
                BigDecimal[] values = totals.computeIfAbsent(
                        line.getAccountCode(), key -> new BigDecimal[]{ZERO, ZERO});
                values[0] = values[0].add(line.getDebitAmount());
                values[1] = values[1].add(line.getCreditAmount());
            }
        }
        List<OpeningClosingDtos.AccountBalance> lines = new ArrayList<>();
        BigDecimal totalDebit = ZERO;
        BigDecimal totalCredit = ZERO;
        for (Map.Entry<String, BigDecimal[]> entry : totals.entrySet()) {
            FinAccount account = accounts.get(entry.getKey());
            OpeningClosingDtos.AccountBalance line = new OpeningClosingDtos.AccountBalance();
            line.setAccountCode(entry.getKey());
            line.setAccountName(account == null ? entry.getKey() : account.getAccountName());
            line.setAccountType(account == null ? "ASSET" : account.getAccountType());
            line.setDebit(entry.getValue()[0].setScale(2, RoundingMode.HALF_UP).toPlainString());
            line.setCredit(entry.getValue()[1].setScale(2, RoundingMode.HALF_UP).toPlainString());
            line.setBalance(entry.getValue()[0].subtract(entry.getValue()[1])
                    .setScale(2, RoundingMode.HALF_UP).toPlainString());
            totalDebit = totalDebit.add(entry.getValue()[0]);
            totalCredit = totalCredit.add(entry.getValue()[1]);
            lines.add(line);
        }
        OpeningClosingDtos.TrialBalanceView view = new OpeningClosingDtos.TrialBalanceView();
        view.setPeriodCode(periodCode);
        view.setLines(lines);
        view.setTotalDebit(totalDebit.setScale(2, RoundingMode.HALF_UP).toPlainString());
        view.setTotalCredit(totalCredit.setScale(2, RoundingMode.HALF_UP).toPlainString());
        view.setBalanced(totalDebit.compareTo(totalCredit) == 0);
        return view;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MultiLedgerDtos.FxInvoiceView createFxInvoice(
            Long tenantId, MultiLedgerDtos.FxInvoiceCmd command) {
        FinLedger ledger = requireLedger(tenantId, command.getLedgerCode());
        FinArInvoice existing = arInvoiceMapper.selectOne(new LambdaQueryWrapper<FinArInvoice>()
                .eq(FinArInvoice::getTenantId, tenantId)
                .eq(FinArInvoice::getLedgerId, ledger.getId())
                .eq(FinArInvoice::getRequestId, command.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            return fxInvoiceView(existing, ledger.getLedgerCode());
        }
        if (partnerMasterGuard != null) {
            partnerMasterGuard.requireInvoiceAllowed(tenantId, command.getPartnerId(),
                    ledger.getLegalEntityCode(), false);
        }
        BigDecimal rate = resolvePartnerOrLedgerRate(tenantId, ledger, command.getPartnerId(),
                command.getCurrencyCode(), command.getInvoiceDate(), command.getExchangeRate());
        BigDecimal base = command.getForeignAmount().multiply(rate)
                .setScale(2, RoundingMode.HALF_UP);
        PaymentTermResolver.ResolvedPaymentTerm paymentTerm = paymentTermResolver == null ? null
                : paymentTermResolver.resolve(tenantId, ledger.getLegalEntityCode(), command.getPartnerId());
        LocalDate dueDate = paymentTerm == null ? null
                : paymentTermResolver.computeDueDate(paymentTerm, command.getInvoiceDate());
        FinArInvoice invoice = new FinArInvoice();
        invoice.setTenantId(tenantId);
        invoice.setLedgerId(ledger.getId());
        invoice.setLegalEntityCode(ledger.getLegalEntityCode());
        invoice.setInvoiceNo(command.getInvoiceNo());
        invoice.setPartnerId(command.getPartnerId());
        invoice.setSourceOrderId(0L);
        invoice.setCurrencyCode(command.getCurrencyCode());
        invoice.setInvoiceDate(command.getInvoiceDate());
        invoice.setStatus("POSTED");
        invoice.setTotalAmount(base);
        invoice.setForeignAmount(command.getForeignAmount());
        invoice.setExchangeRate(rate);
        invoice.setPaymentTermCode(paymentTerm == null ? null : paymentTerm.termCode());
        invoice.setDueDate(dueDate);
        invoice.setRequestId(command.getRequestId());
        invoice.setVersion(0);
        invoice.setDeleted(0);
        invoice.setCreateBy("finance");
        invoice.setUpdateBy("finance");
        arInvoiceMapper.insert(invoice);
        FinArInvoiceLine line = new FinArInvoiceLine();
        line.setTenantId(tenantId);
        line.setInvoiceId(invoice.getId());
        line.setLineNo(1);
        line.setOrderLineId(0L);
        line.setSkuCode("FX-SERVICE");
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(command.getForeignAmount());
        line.setTotalAmount(command.getForeignAmount());
        line.setVersion(0);
        line.setDeleted(0);
        line.setCreateBy("finance");
        line.setUpdateBy("finance");
        arLineMapper.insert(line);
        FinArBalance balance = new FinArBalance();
        balance.setTenantId(tenantId);
        balance.setLedgerId(ledger.getId());
        balance.setPartnerId(command.getPartnerId());
        balance.setCurrencyCode(ledger.getBaseCurrency());
        balance.setInvoiceId(invoice.getId());
        balance.setOriginalAmount(base);
        balance.setReceivedAmount(ZERO);
        balance.setCreditedAmount(ZERO);
        balance.setOutstandingAmount(base);
        balance.setPaymentTermCode(paymentTerm == null ? null : paymentTerm.termCode());
        balance.setDueDate(dueDate);
        balance.setStatus("OPEN");
        balance.setVersion(0);
        balance.setDeleted(0);
        balance.setCreateBy("finance");
        balance.setUpdateBy("finance");
        arBalanceMapper.insert(balance);
        if (creditControlService != null) {
            FinArInvoice creditTarget = new FinArInvoice();
            creditTarget.setId(invoice.getId());
            creditTarget.setInvoiceNo(invoice.getInvoiceNo());
            creditTarget.setPartnerId(invoice.getPartnerId());
            creditTarget.setCurrencyCode(ledger.getBaseCurrency());
            creditTarget.setTotalAmount(base);
            creditControlService.occupyOnInvoice(tenantId, ledger, creditTarget, 0L);
        }
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("SALES_INVOICE");
        posting.setSourceActionId("FX-AR:" + command.getInvoiceNo());
        posting.setPostingType("SALES_INVOICE");
        posting.setBusinessDate(command.getInvoiceDate());
        posting.setCurrencyCode(command.getCurrencyCode());
        posting.setMemo("外币应收账单 " + command.getInvoiceNo());
        posting.setLines(List.of(
                fxLine("1122", base, null, command, rate, true),
                fxLine("6001", base, null, command, rate, false)));
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        invoice.setVoucherId(voucher.getId());
        arInvoiceMapper.updateById(invoice);
        return fxInvoiceView(invoice, ledger.getLedgerCode());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MultiLedgerDtos.FxReceiptView receiveFx(
            Long tenantId, MultiLedgerDtos.FxReceiptCmd command) {
        FinLedger ledger = requireLedger(tenantId, command.getLedgerCode());
        FinReceipt existing = receiptMapper.selectOne(new LambdaQueryWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getLedgerId, ledger.getId())
                .eq(FinReceipt::getRequestId, command.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            return fxReceiptView(existing, ledger.getLedgerCode());
        }
        BigDecimal rate = resolvePartnerOrLedgerRate(tenantId, ledger, command.getPartnerId(),
                command.getCurrencyCode(), command.getReceiptDate(), command.getExchangeRate());
        BigDecimal base = command.getForeignAmount().multiply(rate)
                .setScale(2, RoundingMode.HALF_UP);
        LambdaQueryWrapper<FinArBalance> balanceQuery = new LambdaQueryWrapper<FinArBalance>()
                .eq(FinArBalance::getTenantId, tenantId)
                .eq(FinArBalance::getLedgerId, ledger.getId())
                .eq(FinArBalance::getPartnerId, command.getPartnerId())
                .gt(FinArBalance::getOutstandingAmount, ZERO)
                .orderByAsc(FinArBalance::getId);
        if (command.getInvoiceId() != null) {
            balanceQuery.eq(FinArBalance::getInvoiceId, command.getInvoiceId());
        }
        List<FinArBalance> balances = arBalanceMapper.selectList(balanceQuery);
        if (balances.isEmpty()) {
            throw new BusinessException(409, "没有可核销的未清应收");
        }
        BigDecimal remaining = base;
        Map<Long, BigDecimal> allocatedAmounts = new LinkedHashMap<>();
        for (FinArBalance balance : balances) {
            if (remaining.signum() == 0) {
                break;
            }
            BigDecimal amount = balance.getOutstandingAmount().min(remaining);
            balance.setReceivedAmount(balance.getReceivedAmount().add(amount));
            balance.setOutstandingAmount(balance.getOutstandingAmount().subtract(amount));
            balance.setStatus(balance.getOutstandingAmount().signum() == 0 ? "PAID" : "OPEN");
            balance.setVersion(balance.getVersion() + 1);
            arBalanceMapper.updateById(balance);
            allocatedAmounts.put(balance.getId(), amount);
            remaining = remaining.subtract(amount);
        }
        BigDecimal settled = base.subtract(remaining);
        if (settled.signum() == 0) {
            throw new BusinessException(409, "收款金额未形成核销");
        }
        BigDecimal fxDifference = base.subtract(settled);
        List<LedgerDtos.PostingLine> lines = new ArrayList<>();
        LedgerDtos.PostingLine bank = new LedgerDtos.PostingLine();
        bank.setAccountCode(command.getBankAccountCode() == null ? "1002"
                : command.getBankAccountCode());
        bank.setDebit(base);
        bank.setCurrencyCode(command.getCurrencyCode());
        bank.setExchangeRate(rate);
        bank.setForeignAmount(command.getForeignAmount());
        lines.add(bank);
        LedgerDtos.PostingLine ar = new LedgerDtos.PostingLine();
        ar.setAccountCode("1122");
        ar.setCredit(settled);
        ar.setCurrencyCode(command.getCurrencyCode());
        ar.setExchangeRate(rate);
        ar.setForeignAmount(settled.divide(rate, 2, RoundingMode.HALF_UP));
        lines.add(ar);
        if (fxDifference.signum() > 0) {
            LedgerDtos.PostingLine gain = new LedgerDtos.PostingLine();
            gain.setAccountCode("6603");
            gain.setCredit(fxDifference);
            lines.add(gain);
        } else if (fxDifference.signum() < 0) {
            LedgerDtos.PostingLine loss = new LedgerDtos.PostingLine();
            loss.setAccountCode("6603");
            loss.setDebit(fxDifference.negate());
            lines.add(loss);
        }
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(ledger.getLegalEntityCode());
        posting.setSourceDomain("CUSTOMER_RECEIPT");
        posting.setSourceActionId("FX-RC:" + command.getRequestId());
        posting.setPostingType("CUSTOMER_RECEIPT");
        posting.setBusinessDate(command.getReceiptDate());
        posting.setCurrencyCode(command.getCurrencyCode());
        posting.setMemo("外币收款 " + command.getReferenceNo());
        posting.setLines(lines);
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        FinReceipt receipt = new FinReceipt();
        receipt.setTenantId(tenantId);
        receipt.setLedgerId(ledger.getId());
        receipt.setLegalEntityCode(ledger.getLegalEntityCode());
        receipt.setReceiptNo("FX-RC-" + command.getRequestId());
        receipt.setPartnerId(command.getPartnerId());
        receipt.setAmount(settled);
        receipt.setForeignAmount(command.getForeignAmount());
        receipt.setExchangeRate(rate);
        receipt.setBaseAmount(base);
        receipt.setFxDifference(fxDifference);
        receipt.setCurrencyCode(command.getCurrencyCode());
        receipt.setStatus("CONFIRMED");
        receipt.setRequestId(command.getRequestId());
        receipt.setBankAccountCode(bank.getAccountCode());
        receipt.setReferenceNo(command.getReferenceNo());
        receipt.setConfirmedTime(LocalDateTime.now());
        receipt.setVoucherId(voucher.getId());
        receipt.setVersion(0);
        receipt.setDeleted(0);
        receipt.setCreateBy("finance");
        receipt.setUpdateBy("finance");
        receiptMapper.insert(receipt);
        List<FinReceiptAllocation> createdAllocations = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> entry : allocatedAmounts.entrySet()) {
            FinReceiptAllocation allocation = new FinReceiptAllocation();
            allocation.setTenantId(tenantId);
            allocation.setReceiptId(receipt.getId());
            allocation.setArBalanceId(entry.getKey());
            allocation.setAmount(entry.getValue());
            allocation.setVersion(0);
            allocation.setDeleted(0);
            allocation.setCreateBy("finance");
            allocation.setUpdateBy("finance");
            allocationMapper.insert(allocation);
            createdAllocations.add(allocation);
        }
        if (creditControlService != null && !createdAllocations.isEmpty()) {
            creditControlService.releaseOnReceipt(tenantId, ledger, receipt, createdAllocations);
        }
        return fxReceiptView(receipt, ledger.getLedgerCode());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MultiLedgerDtos.IntercompanyView postIntercompany(
            Long tenantId, MultiLedgerDtos.IntercompanyCmd command) {
        FinIntercompanyLink existing = linkMapper.selectOne(
                new LambdaQueryWrapper<FinIntercompanyLink>()
                        .eq(FinIntercompanyLink::getTenantId, tenantId)
                        .eq(FinIntercompanyLink::getSourceActionId, command.getSourceActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return linkView(existing);
        }
        if (command.getFromLedgerCode().equals(command.getToLedgerCode())) {
            throw new BusinessException(409, "内部往来必须跨账簿");
        }
        FinLedger from = requireLedger(tenantId, command.getFromLedgerCode());
        FinLedger to = requireLedger(tenantId, command.getToLedgerCode());
        if (!command.getCurrencyCode().equals(from.getBaseCurrency())
                || !command.getCurrencyCode().equals(to.getBaseCurrency())) {
            throw new BusinessException(409, "内部往来币种必须与两边账簿本位币一致");
        }
        LedgerDtos.PostingRequest fromPosting = new LedgerDtos.PostingRequest();
        fromPosting.setLedgerCode(from.getLedgerCode());
        fromPosting.setLegalEntityCode(from.getLegalEntityCode());
        fromPosting.setSourceDomain("INTERCOMPANY");
        fromPosting.setSourceActionId("IC-FROM:" + command.getSourceActionId());
        fromPosting.setPostingType("INTERCOMPANY_DUE");
        fromPosting.setBusinessDate(command.getBusinessDate());
        fromPosting.setCurrencyCode(command.getCurrencyCode());
        fromPosting.setMemo("内部往来转出 " + command.getSourceActionId());
        fromPosting.setLines(List.of(
                simpleLine("1221", command.getAmount(), true),
                simpleLine("1002", command.getAmount(), false)));
        LedgerDtos.VoucherView fromVoucher = ledgerPostingService.post(tenantId, fromPosting);
        LedgerDtos.PostingRequest toPosting = new LedgerDtos.PostingRequest();
        toPosting.setLedgerCode(to.getLedgerCode());
        toPosting.setLegalEntityCode(to.getLegalEntityCode());
        toPosting.setSourceDomain("INTERCOMPANY");
        toPosting.setSourceActionId("IC-TO:" + command.getSourceActionId());
        toPosting.setPostingType("INTERCOMPANY_DUE");
        toPosting.setBusinessDate(command.getBusinessDate());
        toPosting.setCurrencyCode(command.getCurrencyCode());
        toPosting.setMemo("内部往来转入 " + command.getSourceActionId());
        toPosting.setLines(List.of(
                simpleLine("1002", command.getAmount(), true),
                simpleLine("2221", command.getAmount(), false)));
        LedgerDtos.VoucherView toVoucher = ledgerPostingService.post(tenantId, toPosting);
        FinIntercompanyLink link = new FinIntercompanyLink();
        link.setTenantId(tenantId);
        link.setSourceActionId(command.getSourceActionId());
        link.setFromLedgerId(from.getId());
        link.setToLedgerId(to.getId());
        link.setAmount(command.getAmount());
        link.setCurrencyCode(command.getCurrencyCode());
        link.setFromVoucherId(fromVoucher.getId());
        link.setToVoucherId(toVoucher.getId());
        link.setStatus("POSTED");
        link.setVersion(0);
        link.setDeleted(0);
        link.setCreateBy("finance");
        link.setUpdateBy("finance");
        try {
            linkMapper.insert(link);
        } catch (DuplicateKeyException exception) {
            FinIntercompanyLink raced = linkMapper.selectOne(
                    new LambdaQueryWrapper<FinIntercompanyLink>()
                            .eq(FinIntercompanyLink::getTenantId, tenantId)
                            .eq(FinIntercompanyLink::getSourceActionId, command.getSourceActionId())
                            .last("LIMIT 1"));
            if (raced != null) {
                return linkView(raced);
            }
            throw exception;
        }
        return linkView(link);
    }

    /** {@inheritDoc} */
    @Override
    public List<MultiLedgerDtos.IntercompanyView> intercompany(Long tenantId) {
        return linkMapper.selectList(new LambdaQueryWrapper<FinIntercompanyLink>()
                        .eq(FinIntercompanyLink::getTenantId, tenantId)
                        .orderByAsc(FinIntercompanyLink::getId))
                .stream().map(this::linkView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public MultiLedgerDtos.CashFlowView cashFlow(
            Long tenantId, String ledgerCode, String periodCode) {
        FinLedger ledger = requireLedger(tenantId, ledgerCode);
        YearMonth month = YearMonth.parse(periodCode);
        List<FinVoucher> vouchers = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledger.getId())
                .eq(FinVoucher::getStatus, "POSTED"));
        Map<Long, FinVoucher> byId = new LinkedHashMap<>();
        for (FinVoucher voucher : vouchers) {
            byId.put(voucher.getId(), voucher);
        }
        Map<String, BigDecimal[]> categories = new LinkedHashMap<>();
        categories.put("OPERATING", new BigDecimal[]{ZERO, ZERO});
        categories.put("INVESTING", new BigDecimal[]{ZERO, ZERO});
        categories.put("FINANCING", new BigDecimal[]{ZERO, ZERO});
        if (!byId.isEmpty()) {
            Map<Long, List<FinVoucherLine>> linesByVoucher = new LinkedHashMap<>();
            for (FinVoucherLine line : lineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                    .eq(FinVoucherLine::getTenantId, tenantId)
                    .in(FinVoucherLine::getVoucherId, byId.keySet()))) {
                linesByVoucher.computeIfAbsent(line.getVoucherId(), key -> new ArrayList<>())
                        .add(line);
            }
            for (Map.Entry<Long, List<FinVoucherLine>> entry : linesByVoucher.entrySet()) {
                FinVoucher voucher = byId.get(entry.getKey());
                if (!periodCode.equals(voucher.getPeriodCode())) {
                    continue;
                }
                BigDecimal cash = ZERO;
                String category = "OPERATING";
                for (FinVoucherLine line : entry.getValue()) {
                    if ("1002".equals(line.getAccountCode())) {
                        cash = cash.add(line.getDebitAmount()).subtract(line.getCreditAmount());
                    } else if ("4001".equals(line.getAccountCode())
                            || "4103".equals(line.getAccountCode())) {
                        category = "FINANCING";
                    } else if (("1221".equals(line.getAccountCode())
                            || "2221".equals(line.getAccountCode())) && !"OPERATING".equals(category)) {
                        category = "INVESTING";
                    } else if ("1221".equals(line.getAccountCode())
                            || "2221".equals(line.getAccountCode())) {
                        category = "INVESTING";
                    }
                }
                if (cash.signum() != 0) {
                    BigDecimal[] bucket = categories.get(category);
                    if (cash.signum() > 0) {
                        bucket[0] = bucket[0].add(cash);
                    } else {
                        bucket[1] = bucket[1].add(cash.negate());
                    }
                }
            }
        }
        BigDecimal netChange = ZERO;
        List<MultiLedgerDtos.CashFlowLine> lines = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> entry : categories.entrySet()) {
            MultiLedgerDtos.CashFlowLine line = new MultiLedgerDtos.CashFlowLine();
            line.setCategory(entry.getKey());
            line.setInflow(entry.getValue()[0].toPlainString());
            line.setOutflow(entry.getValue()[1].toPlainString());
            BigDecimal net = entry.getValue()[0].subtract(entry.getValue()[1]);
            line.setNet(net.setScale(2, RoundingMode.HALF_UP).toPlainString());
            netChange = netChange.add(net);
            lines.add(line);
        }
        BigDecimal openingCash = cashBefore(tenantId, ledger.getId(), month.atDay(1));
        MultiLedgerDtos.CashFlowView view = new MultiLedgerDtos.CashFlowView();
        view.setLedgerCode(ledger.getLedgerCode());
        view.setPeriodCode(periodCode);
        view.setOpeningCash(openingCash.toPlainString());
        view.setNetChange(netChange.setScale(2, RoundingMode.HALF_UP).toPlainString());
        view.setClosingCash(openingCash.add(netChange)
                .setScale(2, RoundingMode.HALF_UP).toPlainString());
        view.setMatchedAdjustment("0.00");
        view.setBankBlockers("period-scoped");
        view.setLines(lines);
        return view;
    }

    private BigDecimal cashBefore(Long tenantId, Long ledgerId, LocalDate date) {
        List<FinVoucher> before = voucherMapper.selectList(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, ledgerId)
                .eq(FinVoucher::getStatus, "POSTED")
                .lt(FinVoucher::getBusinessDate, date));
        if (before.isEmpty()) {
            return ZERO;
        }
        BigDecimal cash = ZERO;
        for (FinVoucherLine line : lineMapper.selectList(new LambdaQueryWrapper<FinVoucherLine>()
                .eq(FinVoucherLine::getTenantId, tenantId)
                .in(FinVoucherLine::getVoucherId,
                        before.stream().map(FinVoucher::getId).toList())
                .eq(FinVoucherLine::getAccountCode, "1002"))) {
            cash = cash.add(line.getDebitAmount()).subtract(line.getCreditAmount());
        }
        return cash.setScale(2, RoundingMode.HALF_UP);
    }

    private LedgerDtos.PostingLine fxLine(
            String accountCode, BigDecimal base, String documentId,
            MultiLedgerDtos.FxInvoiceCmd command, BigDecimal rate, boolean debit) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        if (debit) {
            line.setDebit(base);
        } else {
            line.setCredit(base);
        }
        line.setCurrencyCode(command.getCurrencyCode());
        line.setExchangeRate(rate);
        line.setForeignAmount(command.getForeignAmount());
        line.setSourceDocumentId(command.getInvoiceNo());
        return line;
    }

    private LedgerDtos.PostingLine simpleLine(String accountCode, BigDecimal amount, boolean debit) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        if (debit) {
            line.setDebit(amount);
        } else {
            line.setCredit(amount);
        }
        return line;
    }

    private BigDecimal resolvePartnerOrLedgerRate(
            Long tenantId, FinLedger ledger, Long partnerId, String fromCurrency,
            LocalDate date, BigDecimal provided) {
        if (provided != null && provided.signum() > 0) {
            return provided.setScale(6, RoundingMode.HALF_UP);
        }
        if (fromCurrency.equals(ledger.getBaseCurrency())) {
            return BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
        }
        if (partnerExchangeRateService != null && partnerId != null) {
            try {
                BigDecimal resolved = partnerExchangeRateService.resolveEffectiveRate(
                        tenantId, ledger.getLegalEntityCode(), partnerId,
                        fromCurrency, ledger.getBaseCurrency(), date);
                if (resolved != null && resolved.signum() > 0) {
                    return resolved.setScale(6, RoundingMode.HALF_UP);
                }
            } catch (BusinessException ignored) {
                // 未命中客商自定义汇率时回退本账簿通用及倒数汇率
            }
        }
        return resolveRate(tenantId, ledger, fromCurrency, date, null);
    }

    private BigDecimal resolveRate(
            Long tenantId, FinLedger ledger, String fromCurrency,
            LocalDate date, BigDecimal provided) {
        if (provided != null && provided.signum() > 0) {
            return provided.setScale(6, RoundingMode.HALF_UP);
        }
        if (fromCurrency.equals(ledger.getBaseCurrency())) {
            return BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
        }
        FinExchangeRate direct = findRate(tenantId, ledger.getId(), fromCurrency,
                ledger.getBaseCurrency(), date);
        if (direct != null) {
            return direct.getRateValue();
        }
        FinExchangeRate inverse = findRate(tenantId, ledger.getId(), ledger.getBaseCurrency(),
                fromCurrency, date);
        if (inverse != null) {
            return BigDecimal.ONE.divide(inverse.getRateValue(), 6, RoundingMode.HALF_UP);
        }
        throw new BusinessException(409, "缺少汇率快照: " + fromCurrency + "/"
                + ledger.getBaseCurrency() + " " + date);
    }

    private FinExchangeRate findRate(
            Long tenantId, Long ledgerId, String from, String to, LocalDate date) {
        return rateMapper.selectOne(new LambdaQueryWrapper<FinExchangeRate>()
                .eq(FinExchangeRate::getTenantId, tenantId)
                .eq(FinExchangeRate::getLedgerId, ledgerId)
                .eq(FinExchangeRate::getFromCurrency, from)
                .eq(FinExchangeRate::getToCurrency, to)
                .le(FinExchangeRate::getRateDate, date)
                .orderByDesc(FinExchangeRate::getRateDate)
                .last("LIMIT 1"));
    }

    private FinLedger requireLedger(Long tenantId, String ledgerCode) {
        String code = ledgerCode == null || ledgerCode.isBlank() ? DEFAULT_LEDGER : ledgerCode;
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, code)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "账簿不存在或已停用: " + code);
        }
        return ledger;
    }

    private MultiLedgerDtos.BookView bookView(FinLedger ledger) {
        MultiLedgerDtos.BookView view = new MultiLedgerDtos.BookView();
        view.setId(ledger.getId());
        view.setLedgerCode(ledger.getLedgerCode());
        view.setLedgerName(ledger.getLedgerName());
        view.setLegalEntityCode(ledger.getLegalEntityCode());
        view.setBaseCurrency(ledger.getBaseCurrency());
        view.setStatus(ledger.getStatus() == 1 ? "ACTIVE" : "INACTIVE");
        view.setGeneratedAt(LocalDateTime.now().format(DATE_TIME));
        return view;
    }

    private MultiLedgerDtos.RateView rateView(FinExchangeRate rate, String ledgerCode) {
        MultiLedgerDtos.RateView view = new MultiLedgerDtos.RateView();
        view.setId(rate.getId());
        view.setLedgerCode(ledgerCode);
        view.setFromCurrency(rate.getFromCurrency());
        view.setToCurrency(rate.getToCurrency());
        view.setRateDate(rate.getRateDate().toString());
        view.setRateValue(rate.getRateValue().toPlainString());
        return view;
    }

    private MultiLedgerDtos.FxInvoiceView fxInvoiceView(
            FinArInvoice invoice, String ledgerCode) {
        MultiLedgerDtos.FxInvoiceView view = new MultiLedgerDtos.FxInvoiceView();
        view.setId(invoice.getId());
        view.setLedgerCode(ledgerCode);
        view.setInvoiceNo(invoice.getInvoiceNo());
        view.setCurrencyCode(invoice.getCurrencyCode());
        view.setForeignAmount(invoice.getForeignAmount() == null
                ? null : invoice.getForeignAmount().toPlainString());
        view.setExchangeRate(invoice.getExchangeRate() == null
                ? null : invoice.getExchangeRate().toPlainString());
        view.setBaseAmount(invoice.getTotalAmount().toPlainString());
        view.setVoucherId(invoice.getVoucherId());
        return view;
    }

    private MultiLedgerDtos.FxReceiptView fxReceiptView(
            FinReceipt receipt, String ledgerCode) {
        MultiLedgerDtos.FxReceiptView view = new MultiLedgerDtos.FxReceiptView();
        view.setId(receipt.getId());
        view.setLedgerCode(ledgerCode);
        view.setReceiptNo(receipt.getReceiptNo());
        view.setCurrencyCode(receipt.getCurrencyCode());
        view.setForeignAmount(receipt.getForeignAmount() == null
                ? null : receipt.getForeignAmount().toPlainString());
        view.setExchangeRate(receipt.getExchangeRate() == null
                ? null : receipt.getExchangeRate().toPlainString());
        view.setBaseAmount(receipt.getBaseAmount() == null
                ? null : receipt.getBaseAmount().toPlainString());
        view.setFxDifference(receipt.getFxDifference() == null
                ? null : receipt.getFxDifference().toPlainString());
        view.setVoucherId(receipt.getVoucherId());
        return view;
    }

    private MultiLedgerDtos.IntercompanyView linkView(FinIntercompanyLink link) {
        MultiLedgerDtos.IntercompanyView view = new MultiLedgerDtos.IntercompanyView();
        view.setId(link.getId());
        view.setSourceActionId(link.getSourceActionId());
        view.setFromLedgerCode(ledgerCode(link.getFromLedgerId()));
        view.setToLedgerCode(ledgerCode(link.getToLedgerId()));
        view.setAmount(link.getAmount().toPlainString());
        view.setStatus(link.getStatus());
        view.setFromVoucherId(link.getFromVoucherId());
        view.setToVoucherId(link.getToVoucherId());
        return view;
    }

    private String ledgerCode(Long ledgerId) {
        FinLedger ledger = ledgerMapper.selectById(ledgerId);
        return ledger == null ? String.valueOf(ledgerId) : ledger.getLedgerCode();
    }
}
