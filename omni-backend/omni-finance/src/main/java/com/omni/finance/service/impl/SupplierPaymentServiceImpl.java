package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.PaymentDtos;
import com.omni.finance.entity.FinApBalance;
import com.omni.finance.entity.FinBankOutflow;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPayment;
import com.omni.finance.entity.FinPaymentAllocation;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinBankOutflowMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPaymentAllocationMapper;
import com.omni.finance.mapper.FinPaymentMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.SupplierPaymentApprovalService;
import com.omni.finance.service.SupplierPaymentService;
import com.omni.finance.service.support.PartnerMasterGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 供应商付款与核销实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierPaymentServiceImpl implements SupplierPaymentService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinPaymentMapper paymentMapper;
    private final FinPaymentAllocationMapper allocationMapper;
    private final FinBankOutflowMapper outflowMapper;
    private final FinApBalanceMapper apMapper;
    private final FinLedgerMapper ledgerMapper;
    private final LedgerPostingService ledgerPostingService;
    private final SupplierPaymentApprovalService approvalService;
    private final PlatformTransactionManager transactionManager;
    private final PartnerMasterGuard partnerMasterGuard;

    @Value("${omni.finance.ledger-code:LEDGER-PILOT-01}")
    private String ledgerCode = "LEDGER-PILOT-01";

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentDtos.PaymentView create(
            Long tenantId, PaymentDtos.CreateRequest request) {
        FinLedger ledger = requireAuthorizedDefaultLedger(tenantId);
        Long applicantId = ServiceIdentityContext.require().userId();
        FinPayment existing = paymentMapper.selectOne(new LambdaQueryWrapper<FinPayment>()
                .eq(FinPayment::getTenantId, tenantId)
                .eq(FinPayment::getLedgerId, ledger.getId())
                .eq(FinPayment::getRequestId, request.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            if (!existing.getInvoiceId().equals(request.getInvoiceId())
                    || existing.getAmount().compareTo(scale(request.getAmount())) != 0) {
                throw new BusinessException(409, "相同请求 ID 提交了不同内容");
            }
            if (existing.getApplicantUserId() != null && !existing.getApplicantUserId().equals(applicantId)) {
                throw new BusinessException(403, "原付款申请属于其他申请人");
            }
            return detailedView(existing);
        }
        FinApBalance ap = apMapper.selectOne(new LambdaQueryWrapper<FinApBalance>()
                .eq(FinApBalance::getTenantId, tenantId)
                .eq(FinApBalance::getLedgerId, ledger.getId())
                .eq(FinApBalance::getInvoiceId, request.getInvoiceId())
                .last("LIMIT 1"));
        if (ap == null) {
            throw new BusinessException(409, "账单未形成应付");
        }
        if (!"OPEN".equals(ap.getStatus()) || ap.getOutstandingAmount().signum() <= 0) {
            throw new BusinessException(409, "账单已无未清应付");
        }
        BigDecimal amount = scale(request.getAmount());
        if (amount.compareTo(ap.getOutstandingAmount()) > 0) {
            throw new BusinessException(409, "付款金额超过未清应付");
        }
        if (partnerMasterGuard != null) {
            partnerMasterGuard.requireSupplierPaymentAllowed(tenantId, ap.getSupplierId(),
                    ledger.getLegalEntityCode());
        }
        FinPayment payment = new FinPayment();
        payment.setTenantId(tenantId);
        payment.setLedgerId(ledger.getId());
        payment.setLegalEntityCode(ledger.getLegalEntityCode());
        payment.setPaymentNo("TMP-" + UUID.randomUUID());
        payment.setSupplierId(ap.getSupplierId());
        payment.setInvoiceId(ap.getInvoiceId());
        payment.setAmount(amount);
        payment.setCurrencyCode(ap.getCurrencyCode());
        payment.setStatus("APPLIED");
        payment.setRequestId(request.getRequestId());
        payment.setApplicantUserId(applicantId);
        payment.setMemo(request.getMemo());
        payment.setVersion(0);
        payment.setDeleted(0);
        payment.setCreateBy("payment");
        payment.setUpdateBy("payment");
        try {
            paymentMapper.insert(payment);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "付款请求已存在");
        }
        String paymentNo = "PAY-" + tenantId + "-" + payment.getId();
        paymentMapper.update(null, new LambdaUpdateWrapper<FinPayment>()
                .eq(FinPayment::getTenantId, tenantId)
                .eq(FinPayment::getId, payment.getId())
                .set(FinPayment::getPaymentNo, paymentNo));
        payment.setPaymentNo(paymentNo);
        return toView(payment);
    }

    /** {@inheritDoc} */
    @Override
    public PaymentDtos.PaymentView submit(Long tenantId, Long paymentId, PaymentDtos.SubmitRequest request) {
        return detailedView(approvalService.submit(tenantId, paymentId, request));
    }

    /** {@inheritDoc} */
    @Override
    public PaymentDtos.PaymentView confirm(Long tenantId, Long paymentId, PaymentDtos.ConfirmRequest request) {
        Long cashierId = ServiceIdentityContext.require().userId();
        FinPayment source = readPayment(tenantId, paymentId);
        Long legalEntityId = approvalService.requireScope(tenantId, cashierId, source.getLegalEntityCode());
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        FinPayment confirmed = transaction.execute(status -> executePayment(
                source, cashierId, legalEntityId, request));
        return detailedView(Objects.requireNonNull(confirmed));
    }

    private FinPayment executePayment(FinPayment source, Long cashierId, Long legalEntityId,
                                      PaymentDtos.ConfirmRequest request) {
        Long tenantId = source.getTenantId();
        FinPayment payment = paymentMapper.selectForUpdate(tenantId, source.getId());
        if (payment == null || !source.getLegalEntityCode().equals(payment.getLegalEntityCode())) {
            throw new BusinessException(409, "付款或其法人范围已改变");
        }
        String accountCode = request.getBankAccountCode().strip();
        String referenceNo = request.getReferenceNo().strip();
        if ("CONFIRMED".equals(payment.getStatus())) {
            validateReplay(payment, cashierId, accountCode, referenceNo, request.getPaymentDate());
            return payment;
        }
        approvalService.requireExecution(payment, cashierId, legalEntityId, accountCode);
        if (referenceNo.isBlank()) {
            throw new BusinessException(400, "请输入可核对的银行回单或凭证编号");
        }
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId).eq(FinLedger::getId, payment.getLedgerId())
                .eq(FinLedger::getLegalEntityCode, payment.getLegalEntityCode()).eq(FinLedger::getStatus, 1));
        if (ledger == null) {
            throw new BusinessException(409, "批准的财务账簿不存在或已停用");
        }
        FinApBalance ap = apMapper.selectForUpdateByInvoice(tenantId, payment.getInvoiceId());
        if (ap == null || !payment.getLedgerId().equals(ap.getLedgerId())
                || !payment.getSupplierId().equals(ap.getSupplierId()) || !payment.getCurrencyCode().equals(ap.getCurrencyCode())
                || !"OPEN".equals(ap.getStatus()) || ap.getOutstandingAmount().compareTo(payment.getAmount()) < 0) {
            throw new BusinessException(409, "批准的应付对象不符或未清应付不足");
        }
        if (ap.getOpeningDate() != null && request.getPaymentDate().isBefore(ap.getOpeningDate())) {
            throw new BusinessException(409, "付款日期早于该未清应付的切换日期");
        }
        BigDecimal outstanding = ap.getOutstandingAmount().subtract(payment.getAmount());
        ap.setPaidAmount(ap.getPaidAmount().add(payment.getAmount()));
        ap.setOutstandingAmount(outstanding);
        ap.setStatus(outstanding.signum() == 0 ? "PAID" : "OPEN");
        if (apMapper.updateById(ap) != 1) {
            throw new BusinessException(409, "应付余额更新冲突");
        }
        FinPaymentAllocation allocation = new FinPaymentAllocation();
        allocation.setTenantId(tenantId);
        allocation.setPaymentId(payment.getId());
        allocation.setApBalanceId(ap.getId());
        allocation.setAmount(payment.getAmount());
        allocation.setVersion(0);
        allocation.setDeleted(0);
        allocation.setCreateBy("payment");
        allocation.setUpdateBy("payment");
        allocationMapper.insert(allocation);
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(payment.getLegalEntityCode());
        posting.setSourceDomain("SUPPLIER_PAYMENT");
        posting.setSourceActionId("PAYMENT:" + payment.getPaymentNo());
        posting.setPostingType("SUPPLIER_PAYMENT");
        posting.setBusinessDate(request.getPaymentDate());
        posting.setCurrencyCode(payment.getCurrencyCode());
        posting.setMemo("供应商付款 " + payment.getPaymentNo());
        posting.setLines(List.of(
                postingLine("2202", payment, true),
                postingLine(accountCode, payment, false)));
        LedgerDtos.VoucherView voucher = ledgerPostingService.post(tenantId, posting);
        FinBankOutflow outflow = new FinBankOutflow();
        outflow.setTenantId(tenantId);
        outflow.setLedgerId(payment.getLedgerId());
        outflow.setPaymentId(payment.getId());
        outflow.setPaymentSource(FinBankOutflow.SUPPLIER_PAYMENT);
        outflow.setAmount(payment.getAmount());
        outflow.setCurrencyCode(payment.getCurrencyCode());
        outflow.setOutflowDate(request.getPaymentDate());
        outflow.setReferenceNo(referenceNo);
        outflow.setStatus("POSTED");
        outflow.setVoucherId(voucher.getId());
        outflow.setVersion(0);
        outflow.setDeleted(0);
        outflow.setCreateBy("payment");
        outflow.setUpdateBy("payment");
        outflowMapper.insert(outflow);
        payment.setStatus("CONFIRMED");
        payment.setCashierUserId(cashierId);
        payment.setReferenceNo(referenceNo);
        payment.setConfirmedTime(LocalDateTime.now());
        payment.setVoucherId(voucher.getId());
        payment.setBankOutflowId(outflow.getId());
        if (paymentMapper.updateById(payment) != 1) {
            throw new BusinessException(409, "付款确认时版本已改变");
        }
        SupplierPaymentMetrics.recordAfterCommit("CONFIRMED");
        return payment;
    }

    private void validateReplay(FinPayment payment, Long cashierId, String accountCode, String referenceNo,
                                LocalDate paymentDate) {
        if (payment.getCashierUserId() == null) {
            return;
        }
        if (!payment.getCashierUserId().equals(cashierId)) {
            throw new BusinessException(403, "仅原执行出纳可重试付款确认");
        }
        FinBankOutflow outflow = outflowMapper.selectOne(new LambdaQueryWrapper<FinBankOutflow>()
                .eq(FinBankOutflow::getTenantId, payment.getTenantId())
                .eq(FinBankOutflow::getId, payment.getBankOutflowId()));
        if (outflow == null || !accountCode.equals(payment.getBankAccountCode())
                || !referenceNo.equals(payment.getReferenceNo()) || !paymentDate.equals(outflow.getOutflowDate())) {
            throw new BusinessException(409, "原确认动作已绑定账户、回执及付款日期");
        }
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PaymentDtos.PaymentView> page(
            Long tenantId, PaymentDtos.Query query) {
        int current = query.getPage() == null || query.getPage() < 1 ? 1 : query.getPage();
        int size = query.getSize() == null || query.getSize() < 1 ? 10
                : Math.min(query.getSize(), 100);
        FinLedger ledger = requireAuthorizedDefaultLedger(tenantId);
        LambdaQueryWrapper<FinPayment> wrapper = new LambdaQueryWrapper<FinPayment>()
                .eq(FinPayment::getTenantId, tenantId)
                .eq(FinPayment::getLedgerId, ledger.getId());
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            wrapper.eq(FinPayment::getStatus, query.getStatus());
        }
        if (query.getInvoiceId() != null) {
            wrapper.eq(FinPayment::getInvoiceId, query.getInvoiceId());
        }
        wrapper.orderByDesc(FinPayment::getId);
        Page<FinPayment> page = paymentMapper.selectPage(new Page<>(current, size), wrapper);
        return new PageResult<>(page.getRecords().stream().map(this::toView).toList(),
                page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public PaymentDtos.PaymentView get(Long tenantId, Long id) {
        FinPayment payment = readPayment(tenantId, id);
        approvalService.requireScope(tenantId, ServiceIdentityContext.require().userId(), payment.getLegalEntityCode());
        return detailedView(payment);
    }

    private FinPayment readPayment(Long tenantId, Long id) {
        FinPayment payment = paymentMapper.selectOne(new LambdaQueryWrapper<FinPayment>()
                .eq(FinPayment::getTenantId, tenantId)
                .eq(FinPayment::getId, id)
                .last("LIMIT 1"));
        if (payment == null) {
            throw new BusinessException(404, "付款不存在");
        }
        return payment;
    }

    /** {@inheritDoc} */
    @Override
    public List<PaymentDtos.OutflowView> outflows(Long tenantId) {
        FinLedger ledger = requireAuthorizedDefaultLedger(tenantId);
        return outflowMapper.selectList(new LambdaQueryWrapper<FinBankOutflow>()
                        .eq(FinBankOutflow::getTenantId, tenantId)
                        .eq(FinBankOutflow::getLedgerId, ledger.getId())
                        .eq(FinBankOutflow::getPaymentSource, FinBankOutflow.SUPPLIER_PAYMENT)
                        .orderByDesc(FinBankOutflow::getId))
                .stream().map(outflow -> {
                    PaymentDtos.OutflowView view = new PaymentDtos.OutflowView();
                    view.setId(outflow.getId());
                    view.setPaymentId(outflow.getPaymentId());
                    view.setAmount(outflow.getAmount().toPlainString());
                    view.setCurrencyCode(outflow.getCurrencyCode());
                    view.setOutflowDate(outflow.getOutflowDate().format(DATE));
                    view.setReferenceNo(outflow.getReferenceNo());
                    view.setStatus(outflow.getStatus());
                    view.setVoucherId(outflow.getVoucherId());
                    return view;
                }).toList();
    }

    private FinLedger requireAuthorizedDefaultLedger(Long tenantId) {
        FinLedger ledger = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId)
                .eq(FinLedger::getLedgerCode, ledgerCode)
                .eq(FinLedger::getStatus, 1)
                .last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "财务账簿不存在或已停用");
        }
        approvalService.requireScope(tenantId, ServiceIdentityContext.require().userId(), ledger.getLegalEntityCode());
        return ledger;
    }

    private LedgerDtos.PostingLine postingLine(
            String accountCode, FinPayment payment, boolean debit) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(accountCode);
        line.setSourceDocumentId(payment.getId().toString());
        line.setSourceLineId(payment.getInvoiceId().toString());
        if (debit) {
            line.setDebit(payment.getAmount());
        } else {
            line.setCredit(payment.getAmount());
        }
        return line;
    }

    private BigDecimal scale(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private PaymentDtos.PaymentView detailedView(FinPayment payment) {
        PaymentDtos.PaymentView view = toView(payment);
        view.setApproval(approvalService.view(payment));
        return view;
    }

    private PaymentDtos.PaymentView toView(FinPayment payment) {
        PaymentDtos.PaymentView view = new PaymentDtos.PaymentView();
        view.setId(payment.getId());
        view.setPaymentNo(payment.getPaymentNo());
        view.setInvoiceId(payment.getInvoiceId());
        view.setSupplierId(payment.getSupplierId());
        view.setAmount(payment.getAmount().toPlainString());
        view.setCurrencyCode(payment.getCurrencyCode());
        view.setStatus(payment.getStatus());
        view.setBankAccountCode(payment.getBankAccountCode());
        view.setReferenceNo(payment.getReferenceNo());
        view.setConfirmedTime(payment.getConfirmedTime() == null ? null
                : payment.getConfirmedTime().format(DATE_TIME));
        view.setVoucherId(payment.getVoucherId());
        view.setBankOutflowId(payment.getBankOutflowId());
        view.setVersion(payment.getVersion());
        view.setApplicantUserId(payment.getApplicantUserId());
        view.setCashierUserId(payment.getCashierUserId());
        view.setMemo(payment.getMemo());
        return view;
    }
}
