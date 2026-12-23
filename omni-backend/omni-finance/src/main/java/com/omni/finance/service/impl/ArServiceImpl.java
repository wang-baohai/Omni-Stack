package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.SalesInternalClient;
import com.omni.finance.dto.ArDtos;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.PartnerFinanceDtos;
import com.omni.finance.dto.TaxReceiptDtos;
import com.omni.finance.entity.FinArBalance;
import com.omni.finance.entity.FinArInvoice;
import com.omni.finance.entity.FinArInvoiceLine;
import com.omni.finance.entity.FinCreditNote;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinReceipt;
import com.omni.finance.entity.FinReceiptAllocation;
import com.omni.finance.mapper.FinArBalanceMapper;
import com.omni.finance.mapper.FinArInvoiceLineMapper;
import com.omni.finance.mapper.FinArInvoiceMapper;
import com.omni.finance.mapper.FinArQuotaMapper;
import com.omni.finance.mapper.FinCreditNoteMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinReceiptAllocationMapper;
import com.omni.finance.mapper.FinReceiptMapper;
import com.omni.finance.service.ArService;
import com.omni.finance.service.CreditControlService;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.TaxInvoiceAllocation;
import com.omni.finance.service.support.PartnerMasterGuard;
import com.omni.finance.service.support.PaymentTermResolver;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 应收、回款与贷项服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArServiceImpl implements ArService {

    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999999.99");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinArInvoiceMapper invoiceMapper;
    private final FinArInvoiceLineMapper invoiceLineMapper;
    private final FinArBalanceMapper balanceMapper;
    private final FinArQuotaMapper quotaMapper;
    private final FinReceiptMapper receiptMapper;
    private final FinReceiptAllocationMapper allocationMapper;
    private final FinCreditNoteMapper creditNoteMapper;
    private final FinLedgerMapper ledgerMapper;
    private final SalesInternalClient salesClient;
    private final LedgerPostingService ledgerPostingService;
    private final CreditControlService creditControlService;
    private final ProjectProfitAccounting profitAccounting;
    private final PartnerMasterGuard partnerMasterGuard;
    private final PaymentTermResolver paymentTermResolver;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ArDtos.InvoiceView createInvoice(Long tenantId, ArDtos.CreateInvoiceCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        FinArInvoice existing = invoiceMapper.selectOne(new LambdaQueryWrapper<FinArInvoice>()
                .eq(FinArInvoice::getTenantId, tenantId)
                .eq(FinArInvoice::getLedgerId, ledger.getId())
                .eq(FinArInvoice::getRequestId, command.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            if (existing.getTaxReceiptId() != null) {
                throw new BusinessException(409, "外部票据账单须沿原回执读取");
            }
            return invoiceView(tenantId, existing);
        }
        return invoiceView(tenantId, recordInvoice(ledger, command, null));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void recordTaxInvoice(FinLedger ledger, TaxInvoiceAllocation allocation) {
        var command = new ArDtos.CreateInvoiceCmd();
        command.setOrderId(allocation.orderId());
        command.setInvoiceDate(allocation.receipt().invoiceDate());
        command.setInvoiceNo(allocation.invoiceNo());
        command.setRequestId(allocation.actionKey());
        recordInvoice(ledger, command, allocation);
    }

    private FinArInvoice recordInvoice(FinLedger ledger, ArDtos.CreateInvoiceCmd command, TaxInvoiceAllocation tax) {
        Long tenantId = ledger.getTenantId();
        SalesInternalClient.OrderWithFulfillment source = loadOrder(tenantId, command.getOrderId());
        SalesInternalClient.OrderView order = source.getOrder();
        if (order.getOpeningDate() != null && command.getInvoiceDate().isBefore(order.getOpeningDate())) {
            throw new BusinessException(409, "销售账单日期早于订单切换日");
        }
        if (!"CONFIRMED".equals(order.getStatus())) {
            throw new BusinessException(409, "销售订单未确认，不能开票");
        }
        if (!ledger.getBaseCurrency().equals(order.getCurrencyCode())) {
            throw new BusinessException(409, "订单币种与账簿不一致");
        }
        if (order.getLegalEntityCode() != null && !order.getLegalEntityCode().equals(ledger.getLegalEntityCode())) {
            throw new BusinessException(409, "销售订单与账簿法人不一致");
        }
        if (tax != null && (!Objects.equals(order.getPartnerId(), tax.receipt().partnerId())
                || !Objects.equals(order.getLegalEntityCode(), tax.receipt().legalEntityCode()))) {
            throw new BusinessException(409, "外部回执与销售订单的往来方或法人不一致");
        }
        if (partnerMasterGuard != null) {
            partnerMasterGuard.requireInvoiceAllowed(tenantId, order.getPartnerId(),
                    order.getLegalEntityCode(), tax != null);
        }
        Map<Long, TaxReceiptDtos.Line> taxLines = tax == null ? Map.of() : tax.lines().stream()
                .collect(Collectors.toMap(TaxReceiptDtos.Line::sourceLineId, Function.identity()));
        List<ArDtos.InvoiceLineView> lines = new ArrayList<>();
        BigDecimal total = ZERO;
        int lineNo = 1;
        for (SalesInternalClient.OrderLineView line : order.getLines()) {
            TaxReceiptDtos.Line taxLine = taxLines.get(line.getId());
            if (tax != null && taxLine == null) {
                continue;
            }
            BigDecimal delivered = deliveredNet(source.getFulfillments(), line.getId());
            quotaMapper.insertIgnore(tenantId, ledger.getId(), line.getId());
            BigDecimal invoiced = quotaMapper.selectInvoicedForUpdate(
                    tenantId, ledger.getId(), line.getId());
            BigDecimal invoiceable = delivered.subtract(invoiced == null ? ZERO : invoiced);
            if (taxLine == null && invoiceable.signum() <= 0) {
                continue;
            }
            if (taxLine == null && line.getTaxSnapshot() != null) {
                throw new BusinessException(409, "含税销售行须沿已核对外部票据的过账入口处理");
            }
            BigDecimal price = new BigDecimal(line.getUnitPrice());
            BigDecimal quantity = invoiceable;
            if ((taxLine != null || order.getOpeningDate() != null) && line.getDiscountRate() != null) {
                price = price.multiply(BigDecimal.ONE.subtract(new BigDecimal(line.getDiscountRate())));
            }
            if (taxLine != null) {
                quantity = new BigDecimal(taxLine.quantity());
                if (line.getTaxSnapshot() == null || quantity.compareTo(invoiceable) > 0) {
                    throw new BusinessException(409, "含税销售行未冻结或可开票数量不足");
                }
            }
            BigDecimal amount = quantity.multiply(price).setScale(2, RoundingMode.HALF_UP);
            if (taxLine != null && amount.compareTo(new BigDecimal(taxLine.netAmount())) != 0) {
                throw new BusinessException(409, "销售行与回执未税金额不一致");
            }
            total = total.add(amount);
            ArDtos.InvoiceLineView view = new ArDtos.InvoiceLineView();
            view.setLineNo(lineNo++);
            view.setOrderLineId(line.getId());
            view.setProjectId(line.getProjectId());
            view.setSkuCode(line.getSkuCode());
            view.setQuantity(quantity.toPlainString());
            view.setUnitPrice(price.toPlainString());
            view.setTotalAmount(amount.toPlainString());
            lines.add(view);
        }
        if (lines.isEmpty() || total.signum() <= 0) {
            throw new BusinessException(409, "无可开票的生效交付");
        }
        if (tax != null) {
            if (lines.size() != taxLines.size()) {
                throw new BusinessException(409, "销售原订单缺少回执来源行");
            }
            total = tax.gross();
            if (total.signum() <= 0 || total.compareTo(MAX_AMOUNT) > 0) {
                throw new BusinessException(400, "外部票据含税金额超出可入账范围");
            }
        }
        String operator = tax == null ? "ar" : tax.operator();
        PaymentTermResolver.ResolvedPaymentTerm paymentTerm = paymentTermResolver.resolve(
                tenantId, ledger.getLegalEntityCode(), order.getPartnerId());
        LocalDate dueDate = paymentTermResolver.computeDueDate(paymentTerm, command.getInvoiceDate());
        FinArInvoice invoice = new FinArInvoice();
        invoice.setTenantId(tenantId);
        invoice.setLedgerId(ledger.getId());
        invoice.setLegalEntityCode(ledger.getLegalEntityCode());
        invoice.setInvoiceNo(command.getInvoiceNo());
        invoice.setPartnerId(order.getPartnerId());
        invoice.setSourceOrderId(order.getId());
        invoice.setCurrencyCode(order.getCurrencyCode());
        invoice.setInvoiceDate(command.getInvoiceDate());
        invoice.setStatus("POSTED");
        invoice.setTotalAmount(total);
        invoice.setTaxReceiptId(tax == null ? null : tax.receiptId());
        invoice.setRequestId(command.getRequestId());
        invoice.setPaymentTermCode(paymentTerm.termCode());
        invoice.setDueDate(dueDate);
        invoice.setVersion(0);
        invoice.setDeleted(0);
        invoice.setCreateBy(operator);
        invoice.setUpdateBy(operator);
        invoiceMapper.insert(invoice);
        for (ArDtos.InvoiceLineView view : lines) {
            FinArInvoiceLine entity = new FinArInvoiceLine();
            entity.setTenantId(tenantId);
            entity.setInvoiceId(invoice.getId());
            entity.setLineNo(view.getLineNo());
            entity.setOrderLineId(view.getOrderLineId());
            entity.setProjectId(view.getProjectId());
            entity.setSkuCode(view.getSkuCode());
            entity.setQuantity(new BigDecimal(view.getQuantity()));
            entity.setUnitPrice(new BigDecimal(view.getUnitPrice()));
            entity.setTotalAmount(new BigDecimal(view.getTotalAmount()));
            entity.setVersion(0);
            entity.setDeleted(0);
            entity.setCreateBy(operator);
            entity.setUpdateBy(operator);
            invoiceLineMapper.insert(entity);
            quotaMapper.addInvoiced(tenantId, ledger.getId(), view.getOrderLineId(), entity.getQuantity());
        }
        FinArBalance balance = new FinArBalance();
        balance.setTenantId(tenantId);
        balance.setLedgerId(ledger.getId());
        balance.setPartnerId(order.getPartnerId());
        balance.setCurrencyCode(order.getCurrencyCode());
        balance.setInvoiceId(invoice.getId());
        balance.setOriginalAmount(total);
        balance.setReceivedAmount(ZERO);
        balance.setCreditedAmount(ZERO);
        balance.setOutstandingAmount(total);
        balance.setPaymentTermCode(paymentTerm.termCode());
        balance.setDueDate(dueDate);
        balance.setStatus("OPEN");
        balance.setVersion(0);
        balance.setDeleted(0);
        balance.setCreateBy(operator);
        balance.setUpdateBy(operator);
        balanceMapper.insert(balance);
        creditControlService.occupyOnInvoice(tenantId, ledger, invoice, order.getId());
        if (tax == null) {
            LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting(
                    ledger, "SALES_INVOICE", "AR:" + command.getInvoiceNo(),
                    command.getInvoiceDate(), "1122", "6001", total,
                    "应收账单 " + command.getInvoiceNo()));
            invoiceMapper.update(null, new LambdaUpdateWrapper<FinArInvoice>()
                    .eq(FinArInvoice::getTenantId, tenantId)
                    .eq(FinArInvoice::getId, invoice.getId())
                    .set(FinArInvoice::getVoucherId, voucher.getId()));
            invoice.setVoucherId(voucher.getId());
        }
        return invoice;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ArDtos.ReceiptView receive(Long tenantId, ArDtos.ReceiveCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        FinReceipt existing = receiptMapper.selectOne(new LambdaQueryWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getLedgerId, ledger.getId())
                .eq(FinReceipt::getRequestId, command.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            return receiptView(existing);
        }
        BigDecimal amount = command.getAmount().setScale(2, RoundingMode.HALF_UP);
        List<FinArBalance> open = balanceMapper.selectOpenForUpdate(
                tenantId, ledger.getId(), command.getPartnerId(), command.getReceiptDate());
        BigDecimal outstanding = open.stream().map(FinArBalance::getOutstandingAmount)
                .reduce(ZERO, BigDecimal::add);
        if (amount.compareTo(outstanding) > 0) {
            throw new BusinessException(409, "收款金额超过未清应收");
        }
        FinReceipt receipt = new FinReceipt();
        receipt.setTenantId(tenantId);
        receipt.setLedgerId(ledger.getId());
        receipt.setLegalEntityCode(ledger.getLegalEntityCode());
        receipt.setReceiptNo("TMP-" + UUID.randomUUID());
        receipt.setPartnerId(command.getPartnerId());
        receipt.setAmount(amount);
        receipt.setCurrencyCode(ledger.getBaseCurrency());
        receipt.setStatus("CONFIRMED");
        receipt.setRequestId(command.getRequestId());
        receipt.setBankAccountCode(command.getBankAccountCode());
        receipt.setReferenceNo(command.getReferenceNo());
        receipt.setConfirmedTime(LocalDateTime.now());
        receipt.setVersion(0);
        receipt.setDeleted(0);
        receipt.setCreateBy("ar");
        receipt.setUpdateBy("ar");
        receiptMapper.insert(receipt);
        String receiptNo = "RC-" + tenantId + "-" + receipt.getId();
        receiptMapper.update(null, new LambdaUpdateWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getId, receipt.getId())
                .set(FinReceipt::getReceiptNo, receiptNo));
        receipt.setReceiptNo(receiptNo);
        BigDecimal remaining = amount;
        List<FinReceiptAllocation> receiptAllocations = new ArrayList<>();
        for (FinArBalance balance : open) {
            if (remaining.signum() <= 0) {
                break;
            }
            BigDecimal take = remaining.min(balance.getOutstandingAmount());
            BigDecimal newOutstanding = balance.getOutstandingAmount().subtract(take);
            balanceMapper.update(null, new LambdaUpdateWrapper<FinArBalance>()
                    .eq(FinArBalance::getTenantId, tenantId)
                    .eq(FinArBalance::getId, balance.getId())
                    .set(FinArBalance::getReceivedAmount, balance.getReceivedAmount().add(take))
                    .set(FinArBalance::getOutstandingAmount, newOutstanding)
                    .set(FinArBalance::getStatus, newOutstanding.signum() == 0 ? "PAID" : "OPEN")
                    .setSql("version = version + 1"));
            FinReceiptAllocation allocation = new FinReceiptAllocation();
            allocation.setTenantId(tenantId);
            allocation.setReceiptId(receipt.getId());
            allocation.setArBalanceId(balance.getId());
            allocation.setAmount(take);
            allocation.setVersion(0);
            allocation.setDeleted(0);
            allocation.setCreateBy("ar");
            allocation.setUpdateBy("ar");
            allocationMapper.insert(allocation);
            receiptAllocations.add(allocation);
            remaining = remaining.subtract(take);
        }
        creditControlService.releaseOnReceipt(tenantId, ledger, receipt, receiptAllocations);
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting(
                ledger, "CUSTOMER_RECEIPT", "RC:" + receiptNo, command.getReceiptDate(),
                "1002", "1122", amount, "收款 " + receiptNo));
        receiptMapper.update(null, new LambdaUpdateWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getId, receipt.getId())
                .set(FinReceipt::getVoucherId, voucher.getId()));
        receipt.setVoucherId(voucher.getId());
        return receiptView(receipt);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ArDtos.ReceiptView cancelReceipt(Long tenantId, Long receiptId, ArDtos.CancelReceiptCmd command) {
        FinReceipt receipt = receiptMapper.selectOne(new LambdaQueryWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getId, receiptId)
                .last("FOR UPDATE"));
        if (receipt == null) {
            throw new BusinessException(404, "收款单不存在");
        }
        if ("CANCELLED".equals(receipt.getStatus())) {
            if (command.getRequestId().equals(receipt.getCancelRequestId())) {
                return receiptView(receipt);
            }
            throw new BusinessException(409, "收款单已取消，不得使用不同请求号重复取消");
        }
        if (!"CONFIRMED".equals(receipt.getStatus())) {
            throw new BusinessException(409, "当前收款状态不允许取消: " + receipt.getStatus());
        }
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getId, receipt.getLedgerId())
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "收款单所属账簿不存在");
        }
        List<FinReceiptAllocation> allocations = allocationMapper.selectList(
                new LambdaQueryWrapper<FinReceiptAllocation>()
                        .eq(FinReceiptAllocation::getTenantId, tenantId)
                        .eq(FinReceiptAllocation::getReceiptId, receipt.getId())
                        .orderByAsc(FinReceiptAllocation::getArBalanceId));
        for (FinReceiptAllocation allocation : allocations) {
            FinArBalance balance = balanceMapper.selectForUpdate(tenantId, allocation.getArBalanceId());
            if (balance == null) {
                continue;
            }
            BigDecimal newReceived = balance.getReceivedAmount().subtract(allocation.getAmount()).max(ZERO);
            BigDecimal newOutstanding = balance.getOutstandingAmount().add(allocation.getAmount());
            balanceMapper.update(null, new LambdaUpdateWrapper<FinArBalance>()
                    .eq(FinArBalance::getTenantId, tenantId)
                    .eq(FinArBalance::getId, balance.getId())
                    .set(FinArBalance::getReceivedAmount, newReceived)
                    .set(FinArBalance::getOutstandingAmount, newOutstanding)
                    .set(FinArBalance::getStatus, newOutstanding.signum() > 0 ? "OPEN" : "PAID")
                    .setSql("version = version + 1"));
        }
        creditControlService.rollbackOnReceiptCancel(tenantId, ledger, receipt, allocations);
        Long reversalVoucherId = null;
        if (receipt.getVoucherId() != null) {
            LedgerDtos.ReverseRequest reverseRequest = new LedgerDtos.ReverseRequest();
            reverseRequest.setActionId("RC-CANCEL:" + receipt.getReceiptNo() + ":" + command.getRequestId());
            reverseRequest.setReason(command.getReason());
            reverseRequest.setBusinessDate(command.getCancelDate());
            LedgerDtos.VoucherView reversal = ledgerPostingService.reverse(
                    tenantId, receipt.getVoucherId(), reverseRequest);
            reversalVoucherId = reversal == null ? null : reversal.getId();
        }
        LocalDateTime now = LocalDateTime.now();
        receiptMapper.update(null, new LambdaUpdateWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getId, receipt.getId())
                .set(FinReceipt::getStatus, "CANCELLED")
                .set(FinReceipt::getCancelRequestId, command.getRequestId())
                .set(FinReceipt::getCancelReason, command.getReason())
                .set(FinReceipt::getCancelledTime, now)
                .set(FinReceipt::getReversalVoucherId, reversalVoucherId)
                .set(FinReceipt::getUpdateBy, "ar")
                .setSql("version = version + 1"));
        receipt.setStatus("CANCELLED");
        receipt.setCancelRequestId(command.getRequestId());
        receipt.setCancelReason(command.getReason());
        receipt.setCancelledTime(now);
        receipt.setReversalVoucherId(reversalVoucherId);
        return receiptView(receipt);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ArDtos.BalanceView creditNote(Long tenantId, ArDtos.CreditCmd command) {
        FinLedger ledger = requireLedger(tenantId);
        FinCreditNote existing = creditNoteMapper.selectOne(new LambdaQueryWrapper<FinCreditNote>()
                .eq(FinCreditNote::getTenantId, tenantId)
                .eq(FinCreditNote::getLedgerId, ledger.getId())
                .eq(FinCreditNote::getRequestId, command.getRequestId())
                .last("LIMIT 1"));
        FinArBalance balance = balanceMapper.selectOne(new LambdaQueryWrapper<FinArBalance>()
                .eq(FinArBalance::getTenantId, tenantId)
                .eq(FinArBalance::getLedgerId, ledger.getId())
                .eq(FinArBalance::getInvoiceId, command.getInvoiceId())
                .last("LIMIT 1"));
        if (balance == null) {
            throw new BusinessException(404, "应收账单不存在");
        }
        if (existing != null) {
            if (!Objects.equals(command.getInvoiceId(), existing.getInvoiceId())
                    || command.getAmount().compareTo(existing.getAmount()) != 0
                    || command.getInvoiceLineId() != null && !command.getInvoiceLineId().equals(existing.getInvoiceLineId())) {
                throw new BusinessException(409, "相同贷项请求已绑定原账单、行及金额");
            }
            return balanceView(balanceMapper.selectById(balance.getId()));
        }
        if (balance.getOpeningDate() != null) {
            throw new BusinessException(409, "旧账期初未清不得以当期销售贷项更正原销售金额");
        }
        if (invoiceMapper.exists(new LambdaQueryWrapper<FinArInvoice>()
                .eq(FinArInvoice::getTenantId, tenantId).eq(FinArInvoice::getLedgerId, ledger.getId())
                .eq(FinArInvoice::getId, command.getInvoiceId()).isNotNull(FinArInvoice::getTaxReceiptId))) {
            throw new BusinessException(409, "含税销售账单须沿原外部票据及红字回执处理");
        }
        balance = balanceMapper.selectForUpdate(tenantId, balance.getId());
        BigDecimal amount = command.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(balance.getOutstandingAmount()) > 0) {
            throw new BusinessException(409, "贷项金额超过未清应收");
        }
        LocalDate creditDate = command.getCreditDate() != null ? command.getCreditDate() : LocalDate.now();
        Long invoiceLineId = resolveCreditLine(ledger, command, creditDate, amount);
        BigDecimal newOutstanding = balance.getOutstandingAmount().subtract(amount);
        balanceMapper.update(null, new LambdaUpdateWrapper<FinArBalance>()
                .eq(FinArBalance::getTenantId, tenantId)
                .eq(FinArBalance::getId, balance.getId())
                .set(FinArBalance::getCreditedAmount, balance.getCreditedAmount().add(amount))
                .set(FinArBalance::getOutstandingAmount, newOutstanding)
                .set(FinArBalance::getStatus, newOutstanding.signum() == 0 ? "PAID" : "OPEN")
                .setSql("version = version + 1"));
        FinCreditNote note = new FinCreditNote();
        note.setTenantId(tenantId);
        note.setLedgerId(ledger.getId());
        note.setInvoiceId(command.getInvoiceId());
        note.setInvoiceLineId(invoiceLineId);
        note.setArBalanceId(balance.getId());
        note.setCreditNo("TMP-" + UUID.randomUUID());
        note.setAmount(amount);
        note.setReason(command.getReason());
        note.setStatus("POSTED");
        note.setRequestId(command.getRequestId());
        note.setVersion(0);
        note.setDeleted(0);
        note.setCreateBy("ar");
        note.setUpdateBy("ar");
        creditNoteMapper.insert(note);
        String creditNo = "CN-" + tenantId + "-" + note.getId();
        creditNoteMapper.update(null, new LambdaUpdateWrapper<FinCreditNote>()
                .eq(FinCreditNote::getTenantId, tenantId)
                .eq(FinCreditNote::getId, note.getId())
                .set(FinCreditNote::getCreditNo, creditNo));
        note.setCreditNo(creditNo);
        creditControlService.reverseOnCreditNote(tenantId, ledger, note, balance);
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting(
                ledger, "SALES_CREDIT", "CN:" + creditNo, creditDate,
                "6001", "1122", amount, "贷项 " + creditNo));
        creditNoteMapper.update(null, new LambdaUpdateWrapper<FinCreditNote>()
                .eq(FinCreditNote::getTenantId, tenantId)
                .eq(FinCreditNote::getId, note.getId())
                .set(FinCreditNote::getVoucherId, voucher.getId()));
        return balanceView(balanceMapper.selectById(balance.getId()));
    }

    private Long resolveCreditLine(FinLedger ledger, ArDtos.CreditCmd command, LocalDate creditDate, BigDecimal amount) {
        if (command.getInvoiceLineId() == null && profitAccounting.rule(ledger, YearMonth.from(creditDate)) == null) {
            return null;
        }
        Long tenant = ledger.getTenantId();
        List<FinArInvoiceLine> lines = invoiceLineMapper.selectList(new LambdaQueryWrapper<FinArInvoiceLine>()
                .eq(FinArInvoiceLine::getTenantId, tenant).eq(FinArInvoiceLine::getInvoiceId, command.getInvoiceId()));
        FinArInvoiceLine target;
        if (command.getInvoiceLineId() != null) {
            target = lines.stream().filter(line -> command.getInvoiceLineId().equals(line.getId()))
                    .findFirst().orElseThrow(() -> new BusinessException(409, "贷项原行不属于该应收账单"));
        } else if (lines.stream().anyMatch(line -> line.getProjectId() != null)) {
            if (lines.size() != 1) {
                throw new BusinessException(409, "有项目归属的多行账单须指定原应收账单行");
            }
            target = lines.getFirst();
        } else {
            return null;
        }
        List<FinCreditNote> earlier = creditNoteMapper.selectList(new LambdaQueryWrapper<FinCreditNote>()
                .eq(FinCreditNote::getTenantId, tenant).eq(FinCreditNote::getLedgerId, ledger.getId())
                .eq(FinCreditNote::getInvoiceId, command.getInvoiceId()).eq(FinCreditNote::getStatus, "POSTED")
                .and(matches -> matches.isNull(FinCreditNote::getInvoiceLineId)
                        .or().eq(FinCreditNote::getInvoiceLineId, target.getId()))
                .last("FOR UPDATE"));
        if (lines.size() > 1 && earlier.stream().anyMatch(note -> note.getInvoiceLineId() == null)) {
            throw new BusinessException(409, "原账单有未分配到行的历史贷项，须先核对各行剩余金额");
        }
        BigDecimal credited = earlier.stream().map(FinCreditNote::getAmount).reduce(ZERO, BigDecimal::add);
        if (credited.add(amount).compareTo(target.getTotalAmount()) > 0) {
            throw new BusinessException(409, "贷项累计金额超过原应收行金额");
        }
        return target.getId();
    }

    /** {@inheritDoc} */
    @Override
    public List<ArDtos.BalanceView> balances(Long tenantId, Long partnerId) {
        FinLedger ledger = requireLedger(tenantId);
        LambdaQueryWrapper<FinArBalance> wrapper = new LambdaQueryWrapper<FinArBalance>()
                .eq(FinArBalance::getTenantId, tenantId)
                .eq(FinArBalance::getLedgerId, ledger.getId());
        if (partnerId != null) {
            wrapper.eq(FinArBalance::getPartnerId, partnerId);
        }
        wrapper.orderByAsc(FinArBalance::getId);
        return balanceMapper.selectList(wrapper).stream().map(this::balanceView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<ArDtos.ReceiptView> listReceipts(Long tenantId, Long partnerId) {
        FinLedger ledger = requireLedger(tenantId);
        LambdaQueryWrapper<FinReceipt> wrapper = new LambdaQueryWrapper<FinReceipt>()
                .eq(FinReceipt::getTenantId, tenantId)
                .eq(FinReceipt::getLedgerId, ledger.getId());
        if (partnerId != null) {
            wrapper.eq(FinReceipt::getPartnerId, partnerId);
        }
        wrapper.orderByDesc(FinReceipt::getId).last("LIMIT 200");
        return receiptMapper.selectList(wrapper).stream().map(this::receiptView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public long openBalanceCountByPartner(Long tenantId, Long partnerId) {
        Long count = balanceMapper.selectCount(new LambdaQueryWrapper<FinArBalance>()
                .eq(FinArBalance::getTenantId, tenantId)
                .eq(FinArBalance::getPartnerId, partnerId)
                .eq(FinArBalance::getStatus, "OPEN"));
        return count == null ? 0L : count;
    }

    /** {@inheritDoc} */
    @Override
    public PartnerFinanceDtos.OverdueSummaryVO overdueSummary(Long tenantId, String legalEntityCode, Long partnerId) {
        List<FinLedger> ledgers = ledgerMapper.selectList(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLegalEntityCode, legalEntityCode)
                .eq(FinLedger::getStatus, 1)
                .orderByAsc(FinLedger::getId));
        if (ledgers == null || ledgers.isEmpty()) {
            throw new BusinessException(404, "法人账簿不存在: " + legalEntityCode);
        }
        List<Long> ledgerIds = ledgers.stream().map(FinLedger::getId).toList();
        PaymentTermResolver.ResolvedPaymentTerm term = paymentTermResolver.resolve(
                tenantId, legalEntityCode, partnerId);
        LocalDate today = LocalDate.now();
        LocalDate overdueBefore = today.minusDays(Math.max(0, term.graceDays()));
        List<FinArBalance> balances = balanceMapper.selectList(new LambdaQueryWrapper<FinArBalance>()
                .eq(FinArBalance::getTenantId, tenantId)
                .in(FinArBalance::getLedgerId, ledgerIds)
                .eq(FinArBalance::getPartnerId, partnerId)
                .eq(FinArBalance::getStatus, "OPEN")
                .isNotNull(FinArBalance::getDueDate)
                .lt(FinArBalance::getDueDate, overdueBefore));
        BigDecimal total = ZERO;
        long maxOverdueDays = 0;
        for (FinArBalance balance : balances) {
            total = total.add(balance.getOutstandingAmount() == null ? ZERO : balance.getOutstandingAmount());
            long days = ChronoUnit.DAYS.between(balance.getDueDate(), today);
            if (days > maxOverdueDays) {
                maxOverdueDays = days;
            }
        }
        return PartnerFinanceDtos.OverdueSummaryVO.builder()
                .overdueCount(balances.size())
                .overdueAmount(total.setScale(2, RoundingMode.HALF_UP).toPlainString())
                .maxOverdueDays(maxOverdueDays)
                .blockTriggered(term.overdueBlockEnabled() && !balances.isEmpty())
                .graceDays(term.graceDays())
                .ruleLevel(term.sourceLevel())
                .build();
    }

    private BigDecimal deliveredNet(List<SalesInternalClient.FulfillmentView> fulfillments, Long lineId) {
        BigDecimal net = ZERO;
        for (SalesInternalClient.FulfillmentView fulfillment : fulfillments) {
            if (!lineId.equals(fulfillment.getOrderLineId()) || !"POSTED".equals(fulfillment.getStatus())) {
                continue;
            }
            BigDecimal qty = new BigDecimal(fulfillment.getQuantity());
            if ("DELIVER".equals(fulfillment.getActionType())) {
                net = net.add(qty);
            } else if ("RETURN".equals(fulfillment.getActionType())) {
                net = net.subtract(qty);
            }
        }
        return net;
    }

    private SalesInternalClient.OrderWithFulfillment loadOrder(Long tenantId, Long orderId) {
        R<SalesInternalClient.OrderWithFulfillment> response;
        try {
            response = salesClient.order(tenantId, tenantId, orderId);
        } catch (FeignException exception) {
            throw new BusinessException(503, "销售订单服务暂时不可用");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(409, "销售订单不存在或不可访问");
        }
        return response.getData();
    }

    private LedgerDtos.PostingRequest posting(FinLedger ledger, String domain, String actionId,
                                              LocalDate date, String debitAccount,
                                              String creditAccount, BigDecimal amount, String memo) {
        LedgerDtos.PostingRequest request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(ledger.getLegalEntityCode());
        request.setSourceDomain(domain);
        request.setSourceActionId(actionId);
        request.setPostingType(domain);
        request.setBusinessDate(date);
        request.setCurrencyCode(ledger.getBaseCurrency());
        request.setMemo(memo);
        LedgerDtos.PostingLine debit = new LedgerDtos.PostingLine();
        debit.setAccountCode(debitAccount);
        debit.setDebit(amount);
        LedgerDtos.PostingLine credit = new LedgerDtos.PostingLine();
        credit.setAccountCode(creditAccount);
        credit.setCredit(amount);
        request.setLines(List.of(debit, credit));
        return request;
    }

    private FinLedger requireLedger(Long tenantId) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        return ledger;
    }

    private ArDtos.InvoiceView invoiceView(Long tenantId, FinArInvoice invoice) {
        ArDtos.InvoiceView view = new ArDtos.InvoiceView();
        view.setId(invoice.getId());
        view.setInvoiceNo(invoice.getInvoiceNo());
        view.setPartnerId(invoice.getPartnerId());
        view.setSourceOrderId(invoice.getSourceOrderId());
        view.setCurrencyCode(invoice.getCurrencyCode());
        view.setInvoiceDate(invoice.getInvoiceDate().format(DATE));
        view.setStatus(invoice.getStatus());
        view.setTotalAmount(invoice.getTotalAmount().toPlainString());
        view.setVoucherId(invoice.getVoucherId());
        view.setLines(invoiceLineMapper.selectList(new LambdaQueryWrapper<FinArInvoiceLine>()
                        .eq(FinArInvoiceLine::getTenantId, tenantId)
                        .eq(FinArInvoiceLine::getInvoiceId, invoice.getId())
                        .orderByAsc(FinArInvoiceLine::getLineNo))
                .stream().map(line -> {
                    ArDtos.InvoiceLineView lineView = new ArDtos.InvoiceLineView();
                    lineView.setId(line.getId());
                    lineView.setLineNo(line.getLineNo());
                    lineView.setOrderLineId(line.getOrderLineId());
                    lineView.setProjectId(line.getProjectId());
                    lineView.setSkuCode(line.getSkuCode());
                    lineView.setQuantity(line.getQuantity().toPlainString());
                    lineView.setUnitPrice(line.getUnitPrice().toPlainString());
                    lineView.setTotalAmount(line.getTotalAmount().toPlainString());
                    return lineView;
                }).toList());
        return view;
    }

    private ArDtos.ReceiptView receiptView(FinReceipt receipt) {
        ArDtos.ReceiptView view = new ArDtos.ReceiptView();
        view.setId(receipt.getId());
        view.setReceiptNo(receipt.getReceiptNo());
        view.setPartnerId(receipt.getPartnerId());
        view.setAmount(receipt.getAmount().toPlainString());
        view.setCurrencyCode(receipt.getCurrencyCode());
        view.setStatus(receipt.getStatus());
        view.setReferenceNo(receipt.getReferenceNo());
        if (receipt.getLedgerId() != null) {
            FinLedger ledger = ledgerMapper.selectById(receipt.getLedgerId());
            if (ledger != null) {
                view.setLedgerCode(ledger.getLedgerCode());
            }
        }
        view.setReceiveDate(receipt.getConfirmedTime() == null ? null : receipt.getConfirmedTime().format(DATE_TIME));
        view.setVoucherId(receipt.getVoucherId());
        view.setReversalVoucherId(receipt.getReversalVoucherId());
        view.setCancelReason(receipt.getCancelReason());
        return view;
    }

    private ArDtos.BalanceView balanceView(FinArBalance balance) {
        ArDtos.BalanceView view = new ArDtos.BalanceView();
        view.setId(balance.getId());
        view.setInvoiceId(balance.getInvoiceId());
        view.setPartnerId(balance.getPartnerId());
        view.setCurrencyCode(balance.getCurrencyCode());
        view.setOriginalAmount(balance.getOriginalAmount().toPlainString());
        view.setReceivedAmount(balance.getReceivedAmount().toPlainString());
        view.setCreditedAmount(balance.getCreditedAmount().toPlainString());
        view.setOutstandingAmount(balance.getOutstandingAmount().toPlainString());
        view.setStatus(balance.getStatus());
        view.setPaymentTermCode(balance.getPaymentTermCode());
        view.setDueDate(balance.getDueDate() == null ? null : balance.getDueDate().format(DATE));
        return view;
    }
}
