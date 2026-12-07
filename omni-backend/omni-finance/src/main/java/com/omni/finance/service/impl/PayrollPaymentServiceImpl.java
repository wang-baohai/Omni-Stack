package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.PayrollPaymentDtos;
import com.omni.finance.entity.FinBankOutflow;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPaymentApproval;
import com.omni.finance.entity.FinPayrollHandoff;
import com.omni.finance.entity.FinRuleVersion;
import com.omni.finance.mapper.FinBankOutflowMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPaymentApprovalMapper;
import com.omni.finance.mapper.FinPayrollHandoffMapper;
import com.omni.finance.mapper.FinRuleVersionMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.PayrollPaymentService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** 受控的工资净额批准、独立出纳及现金结果。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollPaymentServiceImpl implements PayrollPaymentService {
    private static final String DOCUMENT = "PAYROLL_BATCH";
    private static final String BUSINESS = PaymentApprovalIntent.PAYROLL;
    private static final String PENDING = "PENDING";
    private static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    private static final String START_FAILED = "START_FAILED";
    private static final String APPROVED = "APPROVED";
    private static final String CONFIRMED = "CONFIRMED";
    private static final Set<String> DECISIONS = Set.of(APPROVED, "REJECTED", "CANCELLED");
    private static final Set<String> NEW_ATTEMPT = Set.of("REJECTED", "CANCELLED");

    private final FinPayrollHandoffMapper handoffs;
    private final FinPaymentApprovalMapper approvals;
    private final FinLedgerMapper ledgers;
    private final FinRuleVersionMapper rules;
    private final FinBankOutflowMapper outflows;
    private final MasterFinancialAccessClient master;
    private final FixedPaymentWorkflow workflow;
    private final PaymentBankAccount bankAccounts;
    private final LedgerPostingService posting;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    public List<PayrollPaymentDtos.View> list(String legalEntityCode) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        master.requireScope(actor.tenantId(), actor.userId(), legalEntityCode);
        return handoffs.selectList(new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, actor.tenantId())
                .eq(FinPayrollHandoff::getLegalEntityCode, legalEntityCode)
                .orderByDesc(FinPayrollHandoff::getId)).stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    public PayrollPaymentDtos.View submit(Long id, PayrollPaymentDtos.Submit request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        FinPayrollHandoff source = require(actor.tenantId(), id, false);
        Long entityId = master.requireScope(actor.tenantId(), actor.userId(), source.getLegalEntityCode());
        FinPaymentApproval previous = findAction(actor.tenantId(), id, request.actionId());
        Long modelId = previous == null ? workflow.publishedModelId(actor.tenantId()) : previous.getModelVersionId();
        FinPaymentApproval frozen;
        try {
            frozen = transact(() -> freeze(actor, id, entityId, modelId, request));
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "付款原申请已变化，请按同一动作重试");
        }
        if (frozen.getProcessInstanceId() == null && PENDING.equals(frozen.getResult())) {
            var outcome = workflow.start(frozen, BUSINESS, "工资付款 " + source.getBatchKey() + " · "
                    + frozen.getCurrencyCode() + " " + frozen.getAmount().toPlainString()
                    + " · 银行科目 " + frozen.getBankAccountCode());
            transact(() -> {
                recordStart(actor.tenantId(), id, frozen.getRequestId(), outcome);
                return null;
            });
        }
        return view(require(actor.tenantId(), id, false));
    }

    private FinPaymentApproval freeze(ServiceRequestIdentity actor, Long id, Long entityId, Long modelId,
                                      PayrollPaymentDtos.Submit request) {
        FinPayrollHandoff batch = require(actor.tenantId(), id, true);
        String bank = request.bankAccountCode().strip();
        FinPaymentApproval previous = findAction(actor.tenantId(), id, request.actionId());
        if (previous != null) {
            if (!actor.userId().equals(previous.getApplicantUserId()) || !entityId.equals(previous.getLegalEntityId())
                    || !request.version().equals(previous.getDocumentVersion()) || !bank.equals(previous.getBankAccountCode())
                    || !previous.getRequestId().equals(batch.getWorkflowRequestId()) || !matches(previous, batch)) {
                throw new BusinessException(409, "工资付款原动作与当前批次、申请人或付款账户不一致");
            }
            return previous;
        }
        if (!Objects.equals(batch.getPaymentVersion(), request.version())
                || (batch.getPaymentStatus() != null && !NEW_ATTEMPT.contains(batch.getPaymentStatus()))) {
            throw new BusinessException(409, "当前工资付款状态或版本不允许新申请");
        }
        verifyAccrual(batch);
        requireRule(batch);
        bankAccounts.require(batch.getTenantId(), batch.getLedgerId(), bank);
        FinPaymentApproval approval = new FinPaymentApproval();
        approval.setTenantId(batch.getTenantId());
        approval.setDocumentType(DOCUMENT);
        approval.setDocumentId(batch.getId());
        approval.setDocumentVersion(batch.getPaymentVersion());
        approval.setActionId(request.actionId());
        approval.setRequestId(UUID.randomUUID().toString());
        approval.setModelVersionId(modelId);
        approval.setApplicantUserId(actor.userId());
        approval.setApplicantName(actor.username());
        approval.setLegalEntityId(entityId);
        approval.setLegalEntityCode(batch.getLegalEntityCode());
        approval.setLedgerId(batch.getLedgerId());
        approval.setCurrencyCode(batch.getCurrencyCode());
        approval.setAmount(batch.getApprovedNetAmount());
        approval.setBankAccountCode(bank);
        var intent = FixedPaymentWorkflow.intent(approval);
        approval.setSnapshotHash(intent.checkedHash(BUSINESS, intent.businessKey()));
        approval.setResult(PENDING);
        approval.setCreateBy(actor.username());
        approvals.insert(approval);
        batch.setWorkflowRequestId(approval.getRequestId());
        batch.setPaymentStatus(PENDING_APPROVAL);
        save(batch);
        return approval;
    }

    private void recordStart(Long tenant, Long id, String requestId, FixedPaymentWorkflow.StartOutcome outcome) {
        FinPayrollHandoff batch = require(tenant, id, true);
        FinPaymentApproval approval = approvals.selectForUpdate(tenant, requestId);
        if (approval == null || !requestId.equals(batch.getWorkflowRequestId()) || !PENDING.equals(approval.getResult())) {
            return;
        }
        if (approval.getProcessInstanceId() != null) {
            return;
        }
        approvals.update(null, approvalUpdate(approval)
                .set(FinPaymentApproval::getProcessInstanceId, outcome.processInstanceId())
                .set(FinPaymentApproval::getLastStartErrorCode, outcome.failureCode()));
        String status = outcome.processInstanceId() == null ? START_FAILED : PENDING_APPROVAL;
        if (!status.equals(batch.getPaymentStatus())) {
            batch.setPaymentStatus(status);
            save(batch);
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void complete(WorkflowStartClient.ProcessCompletedEvent event) {
        PaymentApprovalIntent.Receipt receipt = event.getPaymentApproval();
        Long tenant = ServiceIdentityContext.requireTenantId();
        if (!"workflow.process.completed.v1".equals(event.getEventType()) || !"omni-workflow".equals(event.getProducer())
                || !BUSINESS.equals(event.getBusinessType()) || !tenant.equals(event.getTenantId())
                || receipt == null || !StringUtils.hasText(receipt.requestId()) || receipt.actorUserId() == null
                || receipt.actorUserId() <= 0 || !StringUtils.hasText(event.getEventId())
                || !StringUtils.hasText(event.getProcessInstanceId()) || event.getResult() == null
                || !DECISIONS.contains(event.getResult())) {
            throw new BusinessException(409, "工资付款审批回执无效");
        }
        FinPayrollHandoff known = handoffs.selectOne(new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenant).eq(FinPayrollHandoff::getWorkflowRequestId, receipt.requestId()));
        if (known == null) {
            return;
        }
        FinPayrollHandoff batch = require(tenant, known.getId(), true);
        if (!receipt.requestId().equals(batch.getWorkflowRequestId())) {
            return;
        }
        FinPaymentApproval approval = approvals.selectForUpdate(tenant, receipt.requestId());
        if (!matches(approval, batch) || !Objects.equals(receipt.modelVersionId(), approval.getModelVersionId())
                || !Objects.equals(receipt.applicantUserId(), approval.getApplicantUserId())
                || !Objects.equals(receipt.snapshotHash(), approval.getSnapshotHash())
                || !FixedPaymentWorkflow.intent(approval).businessKey().equals(event.getBusinessKey())
                || (approval.getProcessInstanceId() != null && !approval.getProcessInstanceId().equals(event.getProcessInstanceId()))
                || (APPROVED.equals(event.getResult()) && receipt.actorUserId().equals(approval.getApplicantUserId()))
                || ("CANCELLED".equals(event.getResult()) && !receipt.actorUserId().equals(approval.getApplicantUserId()))) {
            throw new BusinessException(409, "工资付款回执与冻结快照不一致");
        }
        if (!PENDING.equals(approval.getResult())) {
            if (event.getEventId().equals(approval.getDecisionEventId()) && event.getResult().equals(approval.getResult())
                    && receipt.actorUserId().equals(approval.getDecisionUserId())) {
                return;
            }
            throw new BusinessException(409, "工资付款已有其他完成回执");
        }
        if (!PENDING_APPROVAL.equals(batch.getPaymentStatus()) && !START_FAILED.equals(batch.getPaymentStatus())) {
            throw new BusinessException(409, "工资付款不在待审批状态");
        }
        approvals.update(null, approvalUpdate(approval)
                .set(FinPaymentApproval::getProcessInstanceId, event.getProcessInstanceId())
                .set(FinPaymentApproval::getResult, event.getResult())
                .set(FinPaymentApproval::getDecisionEventId, event.getEventId())
                .set(FinPaymentApproval::getDecisionUserId, receipt.actorUserId())
                .set(FinPaymentApproval::getLastStartErrorCode, null));
        batch.setPaymentStatus(event.getResult());
        save(batch);
        observe(event.getResult(), batch.getId());
    }

    /** {@inheritDoc} */
    @Override
    public PayrollPaymentDtos.View confirm(Long id, PayrollPaymentDtos.Confirm request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        FinPayrollHandoff source = require(actor.tenantId(), id, false);
        Long entityId = master.requireScope(actor.tenantId(), actor.userId(), source.getLegalEntityCode());
        try {
            return transact(() -> execute(actor, id, entityId, request));
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "出纳动作或实际回单已关联其他工资批次");
        } catch (LedgerPostingRejection rejection) {
            Metrics.counter("omni.finance.payroll.payment", "result", "execution_failed").increment();
            log.warn("工资付款暂未过账: batchId={}, reason={}", id, rejection.reason());
            throw rejection;
        }
    }

    private PayrollPaymentDtos.View execute(ServiceRequestIdentity actor, Long id, Long entityId, PayrollPaymentDtos.Confirm request) {
        FinPayrollHandoff batch = require(actor.tenantId(), id, true);
        boolean paid = CONFIRMED.equals(batch.getPaymentStatus());
        if (!paid && !APPROVED.equals(batch.getPaymentStatus())) {
            throw new BusinessException(409, "工资付款待独立审批");
        }
        FinPaymentApproval approval = approvals.selectForUpdate(batch.getTenantId(), batch.getWorkflowRequestId());
        if (!matches(approval, batch) || !APPROVED.equals(approval.getResult()) || approval.getDecisionUserId() == null
                || !StringUtils.hasText(approval.getDecisionEventId()) || !Objects.equals(entityId, approval.getLegalEntityId())) {
            throw new BusinessException(409, "原工资付款缺少有效的批准回执");
        }
        if (actor.userId().equals(approval.getApplicantUserId()) || actor.userId().equals(approval.getDecisionUserId())) {
            throw new BusinessException(403, "工资付款须由独立出纳确认");
        }
        String reference = request.referenceNo().strip();
        if (request.amount().compareTo(batch.getApprovedNetAmount()) != 0
                || !approval.getBankAccountCode().equals(request.bankAccountCode().strip())) {
            throw new BusinessException(409, "实际工资金额或银行科目与冻结的批准范围不符");
        }
        if (paid) {
            FinBankOutflow existing = outflow(batch);
            if (!actor.userId().equals(batch.getCashierUserId()) || existing == null
                    || !request.actionId().equals(batch.getExecutionActionId()) || !reference.equals(existing.getReferenceNo())
                    || !request.paymentDate().equals(existing.getOutflowDate())) {
                throw new BusinessException(409, "已出账的工资付款须按原出纳、动作、日期与回单查询");
            }
            return view(batch);
        }
        verifyAccrual(batch);
        if (request.paymentDate().isBefore(YearMonth.parse(batch.getPeriodCode()).atDay(1))
                || request.paymentDate().isAfter(LocalDate.now())) {
            throw new BusinessException(409, "实际付款日期应在本工资期间开始后且已发生");
        }
        bankAccounts.require(batch.getTenantId(), batch.getLedgerId(), approval.getBankAccountCode());
        if (outflows.exists(new LambdaQueryWrapper<FinBankOutflow>()
                .eq(FinBankOutflow::getTenantId, batch.getTenantId()).eq(FinBankOutflow::getLedgerId, batch.getLedgerId())
                .eq(FinBankOutflow::getReferenceNo, reference).eq(FinBankOutflow::getStatus, "POSTED"))) {
            throw new BusinessException(409, "该回单已登记实际银行出账");
        }
        LedgerDtos.VoucherView voucher = posting.postPayrollPayment(batch.getTenantId(), postingRequest(batch, approval, request.paymentDate()));
        FinBankOutflow cash = new FinBankOutflow();
        cash.setTenantId(batch.getTenantId());
        cash.setLedgerId(batch.getLedgerId());
        cash.setPaymentId(batch.getId());
        cash.setPaymentSource(FinBankOutflow.PAYROLL_PAYMENT);
        cash.setAmount(batch.getApprovedNetAmount());
        cash.setCurrencyCode(batch.getCurrencyCode());
        cash.setOutflowDate(request.paymentDate());
        cash.setReferenceNo(reference);
        cash.setVoucherId(voucher.getId());
        cash.setStatus("POSTED");
        cash.setVersion(0);
        cash.setDeleted(0);
        cash.setCreateBy(actor.username());
        cash.setUpdateBy(actor.username());
        outflows.insert(cash);
        batch.setPaymentStatus(CONFIRMED);
        batch.setExecutionActionId(request.actionId());
        batch.setCashierUserId(actor.userId());
        batch.setPaymentVoucherId(voucher.getId());
        batch.setBankOutflowId(cash.getId());
        batch.setSettlementReference(reference);
        save(batch);
        observe(CONFIRMED, batch.getId());
        return view(batch);
    }

    private LedgerDtos.PostingRequest postingRequest(FinPayrollHandoff batch, FinPaymentApproval approval, LocalDate date) {
        LedgerDtos.PostingRequest request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(batch.getLedgerCode());
        request.setLegalEntityCode(batch.getLegalEntityCode());
        request.setCurrencyCode(batch.getCurrencyCode());
        request.setBusinessDate(date);
        request.setSourceDomain(LedgerPostingService.PAYROLL_PAYMENT);
        request.setPostingType(LedgerPostingService.PAYROLL_PAYMENT);
        request.setSourceActionId("PAYROLL:" + batch.getBatchKey() + ":PAY");
        request.setMemo("工资批准净额支付 " + batch.getBatchKey());
        LedgerDtos.PostingLine payable = line(batch, "2211");
        payable.setDebit(batch.getApprovedNetAmount());
        LedgerDtos.PostingLine bank = line(batch, approval.getBankAccountCode());
        bank.setCredit(batch.getApprovedNetAmount());
        request.setLines(List.of(payable, bank));
        return request;
    }

    private LedgerDtos.PostingLine line(FinPayrollHandoff batch, String account) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        line.setSourceDocumentId(batch.getBatchKey());
        line.setSourceLineId(batch.getId().toString());
        return line;
    }

    private void verifyAccrual(FinPayrollHandoff batch) {
        if (batch.getVoucherId() == null || batch.getApprovedNetAmount() == null || batch.getApprovedNetAmount().signum() <= 0) {
            throw new BusinessException(409, "工资批次需已计提且有明确批准的可付净额");
        }
        FinLedger ledger = ledgers.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, batch.getTenantId()).eq(FinLedger::getId, batch.getLedgerId())
                .eq(FinLedger::getLedgerCode, batch.getLedgerCode()).eq(FinLedger::getLegalEntityCode, batch.getLegalEntityCode())
                .eq(FinLedger::getBaseCurrency, batch.getCurrencyCode()).eq(FinLedger::getStatus, 1));
        LedgerDtos.VoucherView accrued = posting.get(batch.getTenantId(), batch.getVoucherId());
        if (ledger == null || !"POSTED".equals(accrued.getStatus()) || !"PAYROLL".equals(accrued.getPostingType())
                || !("PAYROLL:" + batch.getBatchKey()).equals(accrued.getSourceActionId())
                || !batch.getLegalEntityCode().equals(accrued.getLegalEntityCode()) || !batch.getCurrencyCode().equals(accrued.getCurrencyCode())
                || accrued.getLines().stream().noneMatch(line -> "2211".equals(line.getAccountCode())
                        && batch.getTotalAmount().compareTo(new BigDecimal(line.getCredit())) == 0)) {
            throw new BusinessException(409, "原工资计提凭证与当前账簿及批次金额不符");
        }
    }

    private void requireRule(FinPayrollHandoff batch) {
        if (!rules.exists(new LambdaQueryWrapper<FinRuleVersion>().eq(FinRuleVersion::getTenantId, batch.getTenantId())
                .eq(FinRuleVersion::getLedgerId, batch.getLedgerId()).eq(FinRuleVersion::getRuleCode, LedgerPostingService.PAYROLL_PAYMENT_RULE)
                .eq(FinRuleVersion::getStatus, "ACTIVE").le(FinRuleVersion::getEffectiveFrom, LocalDate.now()))) {
            throw new BusinessException(409, "当前账簿缺少生效的工资付款规则");
        }
    }

    private boolean matches(FinPaymentApproval approval, FinPayrollHandoff batch) {
        return approval != null && DOCUMENT.equals(approval.getDocumentType()) && batch.getId().equals(approval.getDocumentId())
                && batch.getLedgerId().equals(approval.getLedgerId()) && batch.getCurrencyCode().equals(approval.getCurrencyCode())
                && batch.getLegalEntityCode().equals(approval.getLegalEntityCode()) && batch.getApprovedNetAmount() != null
                && batch.getApprovedNetAmount().compareTo(approval.getAmount()) == 0;
    }

    private FinPaymentApproval findAction(Long tenant, Long id, String actionId) {
        return approvals.selectOne(new LambdaQueryWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, tenant).eq(FinPaymentApproval::getDocumentType, DOCUMENT)
                .eq(FinPaymentApproval::getDocumentId, id).eq(FinPaymentApproval::getActionId, actionId));
    }

    private LambdaUpdateWrapper<FinPaymentApproval> approvalUpdate(FinPaymentApproval approval) {
        return new LambdaUpdateWrapper<FinPaymentApproval>().eq(FinPaymentApproval::getTenantId, approval.getTenantId())
                .eq(FinPaymentApproval::getId, approval.getId());
    }

    private FinPayrollHandoff require(Long tenant, Long id, boolean lock) {
        FinPayrollHandoff batch = handoffs.selectOne(new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenant).eq(FinPayrollHandoff::getId, id).last(lock, "FOR UPDATE"));
        if (batch == null) {
            throw new BusinessException(404, "财务尚未受理工资批次");
        }
        return batch;
    }

    private void save(FinPayrollHandoff batch) {
        if (handoffs.updateById(batch) != 1) {
            throw new BusinessException(409, "工资付款状态已有变化，请核对原动作");
        }
    }

    private FinBankOutflow outflow(FinPayrollHandoff batch) {
        return batch.getBankOutflowId() == null ? null : outflows.selectOne(new LambdaQueryWrapper<FinBankOutflow>()
                .eq(FinBankOutflow::getTenantId, batch.getTenantId()).eq(FinBankOutflow::getId, batch.getBankOutflowId())
                .eq(FinBankOutflow::getPaymentId, batch.getId()).eq(FinBankOutflow::getPaymentSource, FinBankOutflow.PAYROLL_PAYMENT));
    }

    private PayrollPaymentDtos.View view(FinPayrollHandoff batch) {
        FinPaymentApproval approval = batch.getWorkflowRequestId() == null ? null : approvals.selectOne(
                new LambdaQueryWrapper<FinPaymentApproval>().eq(FinPaymentApproval::getTenantId, batch.getTenantId())
                        .eq(FinPaymentApproval::getRequestId, batch.getWorkflowRequestId()));
        FinBankOutflow cash = outflow(batch);
        return new PayrollPaymentDtos.View(batch.getId(), batch.getBatchKey(), batch.getLegalEntityCode(), batch.getPeriodCode(),
                batch.getCurrencyCode(), batch.getTotalAmount().toPlainString(), decimal(batch.getApprovedNetAmount()),
                batch.getApprovedNetAmount() == null ? null : decimal(batch.getTotalAmount().subtract(batch.getApprovedNetAmount())),
                batch.getPaymentVersion(), status(batch), batch.getVoucherId(), batch.getPaymentVoucherId(), batch.getBankOutflowId(),
                approval == null ? null : approval.getBankAccountCode(), batch.getWorkflowRequestId(),
                approval == null ? null : approval.getProcessInstanceId(), approval == null ? null : approval.getActionId(),
                approval == null ? null : approval.getDocumentVersion(), approval == null ? null : approval.getDecisionUserId(),
                batch.getCashierUserId(), cash == null ? null : cash.getReferenceNo(), cash == null ? null : cash.getOutflowDate(),
                approval == null ? null : approval.getLastStartErrorCode());
    }

    /** {@inheritDoc} */
    @Override
    public PayrollPaymentDtos.HandoffStatus handoffStatus(Long tenantId, String batchKey, String handoffActionId) {
        FinPayrollHandoff batch = handoffs.selectOne(new LambdaQueryWrapper<FinPayrollHandoff>()
                .eq(FinPayrollHandoff::getTenantId, tenantId).eq(FinPayrollHandoff::getBatchKey, batchKey)
                .eq(FinPayrollHandoff::getHandoffActionId, handoffActionId));
        if (batch == null) {
            throw new BusinessException(404, "未找到原工资交接批次");
        }
        return new PayrollPaymentDtos.HandoffStatus(batch.getBatchKey(), status(batch), decimal(batch.getApprovedNetAmount()),
                batch.getVoucherId(), batch.getPaymentVoucherId());
    }

    private String status(FinPayrollHandoff batch) {
        if (batch.getPaymentStatus() != null) { return batch.getPaymentStatus(); }
        if (batch.getVoucherId() == null) { return "AWAITING_ACCRUAL"; }
        if (batch.getApprovedNetAmount() == null) { return "AWAITING_NET"; }
        return batch.getApprovedNetAmount().signum() == 0 ? "NO_CASH_DUE" : "READY";
    }

    private String decimal(BigDecimal amount) {
        return amount == null ? null : amount.toPlainString();
    }

    private <T> T transact(Supplier<T> operation) {
        return new TransactionTemplate(transactionManager).execute(status -> operation.get());
    }

    private void observe(String outcome, Long batchId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                Metrics.counter("omni.finance.payroll.payment", "result", outcome.toLowerCase(java.util.Locale.ROOT)).increment();
                log.info("工资付款状态确认: batchId={}, result={}", batchId, outcome);
            }
        });
    }
}
