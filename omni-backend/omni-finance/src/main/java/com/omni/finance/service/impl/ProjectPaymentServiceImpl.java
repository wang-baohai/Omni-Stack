package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.PaymentDtos;
import com.omni.finance.dto.ProjectFinanceDtos.AdvancePayRequest;
import com.omni.finance.dto.ProjectFinanceDtos.PaymentDocument;
import com.omni.finance.dto.ProjectFinanceDtos.PaymentSubmitRequest;
import com.omni.finance.dto.ProjectFinanceDtos.PaymentView;
import com.omni.finance.entity.FinAdvance;
import com.omni.finance.entity.FinAdvanceWriteOff;
import com.omni.finance.entity.FinBankOutflow;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPaymentApproval;
import com.omni.finance.entity.FinProjectPayment;
import com.omni.finance.entity.FinReimbursement;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinAdvanceMapper;
import com.omni.finance.mapper.FinAdvanceWriteOffMapper;
import com.omni.finance.mapper.FinBankOutflowMapper;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPaymentApprovalMapper;
import com.omni.finance.mapper.FinProjectPaymentMapper;
import com.omni.finance.mapper.FinReimbursementMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.ProjectPaymentService;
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
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 同一项目原单的业务核准与现金确认通过各自的凭据追溯。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ProjectPaymentServiceImpl implements ProjectPaymentService {

    private static final String BUSINESS = PaymentApprovalIntent.PROJECT;
    private static final String PENDING = "PENDING";
    private static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    private static final String START_FAILED = "START_FAILED";
    private static final String APPROVED = "APPROVED";
    private static final String CONFIRMED = "CONFIRMED";
    private static final Set<String> DECISIONS = Set.of(APPROVED, "REJECTED", "CANCELLED");
    private static final Set<String> RESUBMITTABLE = Set.of("REJECTED", "CANCELLED");
    private static final Set<String> PAID_ADVANCE = Set.of("PAID", "WRITTEN_OFF");

    private final FinProjectPaymentMapper payments;
    private final FinPaymentApprovalMapper approvals;
    private final FinAdvanceMapper advances;
    private final FinReimbursementMapper reimbursements;
    private final FinAdvanceWriteOffMapper writeOffs;
    private final FinBankOutflowMapper outflows;
    private final FinLedgerMapper ledgers;
    private final FinVoucherMapper vouchers;
    private final ProjectPaymentAccess projectAccess;
    private final PaymentBankAccount bankAccounts;
    private final FixedPaymentWorkflow workflow;
    private final LedgerPostingService postingService;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    public PaymentView submit(PaymentDocument document, Long documentId, PaymentSubmitRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Source source = source(actor.tenantId(), document, documentId, false);
        ProjectPaymentAccess.Scope scope = authorized(actor, source);
        if (!actor.userId().equals(source.applicantId())) {
            throw new BusinessException(403, "仅原申请人可提交项目付款");
        }
        FinPaymentApproval prior = findAction(actor.tenantId(), document, documentId, request.getActionId());
        if (prior == null) {
            scope.requireActive();
            requireApprovedSource(source);
        }
        Long modelId = prior == null ? workflow.publishedModelId(actor.tenantId()) : prior.getModelVersionId();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Submission frozen = Objects.requireNonNull(transaction.execute(state ->
                freeze(actor, document, documentId, request, scope, modelId)));
        FinPaymentApproval approval = frozen.approval();
        if (approval.getProcessInstanceId() != null || !PENDING.equals(approval.getResult())) {
            return view(frozen.payment(), approval);
        }
        String title = (document == PaymentDocument.PROJECT_ADVANCE ? "项目借支付款 " : "项目报销付款 ")
                + source.number() + " · 项目 " + source.projectId() + " · "
                + approval.getCurrencyCode() + " " + approval.getAmount().toPlainString()
                + " · 银行科目 " + approval.getBankAccountCode();
        FixedPaymentWorkflow.StartOutcome started = workflow.start(approval, BUSINESS, title);
        FinProjectPayment payment = transaction.execute(state -> recordStart(
                actor.tenantId(), document, documentId, approval.getRequestId(), started));
        return view(Objects.requireNonNull(payment), null);
    }

    /** {@inheritDoc} */
    @Override
    public PaymentView confirm(PaymentDocument document, Long documentId, AdvancePayRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Source source = source(actor.tenantId(), document, documentId, false);
        ProjectPaymentAccess.Scope scope = authorized(actor, source);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        try {
            return transaction.execute(state -> execute(actor, document, documentId, request, scope));
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "出纳确认动作已关联其他付款");
        }
    }

    /** {@inheritDoc} */
    @Override
    public List<PaymentView> list(Long projectId) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        ProjectPaymentAccess.Scope scope = projectAccess.require(actor, projectId);
        return payments.selectList(new LambdaQueryWrapper<FinProjectPayment>()
                        .eq(FinProjectPayment::getTenantId, actor.tenantId())
                        .eq(FinProjectPayment::getProjectId, projectId)
                        .eq(FinProjectPayment::getLegalEntityCode, scope.legalEntityCode())
                        .orderByDesc(FinProjectPayment::getId))
                .stream().map(payment -> view(payment, null)).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void complete(WorkflowStartClient.ProcessCompletedEvent event) {
        PaymentApprovalIntent.Receipt receipt = event.getPaymentApproval();
        if (!"workflow.process.completed.v1".equals(event.getEventType()) || !"omni-workflow".equals(event.getProducer())
                || !BUSINESS.equals(event.getBusinessType()) || !Objects.equals(event.getTenantId(), ServiceIdentityContext.requireTenantId())
                || receipt == null || !StringUtils.hasText(receipt.requestId()) || receipt.actorUserId() == null
                || receipt.actorUserId() <= 0 || !StringUtils.hasText(event.getEventId())
                || !StringUtils.hasText(event.getProcessInstanceId()) || event.getResult() == null
                || !DECISIONS.contains(event.getResult())) {
            throw new BusinessException(409, "项目付款审批回执不完整或来源不符");
        }
        Long tenantId = event.getTenantId();
        FinProjectPayment known = paymentByRequest(tenantId, receipt.requestId());
        if (known == null) {
            return;
        }
        PaymentDocument document = PaymentDocument.valueOf(known.getDocumentType());
        Source source = source(tenantId, document, known.getDocumentId(), true);
        FinProjectPayment payment = payment(tenantId, document, known.getDocumentId(), true);
        if (!receipt.requestId().equals(payment.getWorkflowRequestId())) {
            return;
        }
        FinPaymentApproval approval = approvals.selectForUpdate(tenantId, receipt.requestId());
        verifyReceipt(event, receipt, approval, payment);
        if (!PENDING.equals(approval.getResult())) {
            if (event.getEventId().equals(approval.getDecisionEventId()) && event.getResult().equals(approval.getResult())
                    && receipt.actorUserId().equals(approval.getDecisionUserId())) {
                log.info("项目付款已复用审批回执: tenantId={}, requestId={}, eventId={}",
                        tenantId, receipt.requestId(), event.getEventId());
                return;
            }
            throw new BusinessException(409, "项目付款已有不同的完成回执");
        }
        if (!PENDING_APPROVAL.equals(payment.getStatus()) && !START_FAILED.equals(payment.getStatus())) {
            throw new BusinessException(409, "项目付款不在待审批状态");
        }
        if (APPROVED.equals(event.getResult())) {
            requireApprovedSource(source);
            requireSameSource(payment, source);
        }
        updateApproval(approval, event.getProcessInstanceId(), null, event.getResult(), receipt.actorUserId(), event.getEventId());
        payment.setStatus(event.getResult());
        save(payment);
        recordAfterCommit(payment.getDocumentType(), payment.getStatus());
    }

    private Submission freeze(ServiceRequestIdentity actor, PaymentDocument document, Long id,
                              PaymentSubmitRequest request, ProjectPaymentAccess.Scope scope, Long modelId) {
        Long tenantId = actor.tenantId();
        Source source = source(tenantId, document, id, true);
        requireScope(scope, source);
        if (!actor.userId().equals(source.applicantId())) {
            throw new BusinessException(403, "仅原申请人可提交项目付款");
        }
        FinProjectPayment payment = payment(tenantId, document, id, true);
        FinPaymentApproval existing = findAction(tenantId, document, id, request.getActionId());
        String accountCode = request.getBankAccountCode().strip();
        if (existing != null) {
            if (payment == null || !existing.getRequestId().equals(payment.getWorkflowRequestId())
                    || !request.getVersion().equals(existing.getDocumentVersion())
                    || !accountCode.equals(existing.getBankAccountCode())
                    || !scope.legalEntityId().equals(existing.getLegalEntityId())) {
                throw new BusinessException(409, "原项目付款申请与当前快照不一致");
            }
            if (!CONFIRMED.equals(payment.getStatus())) {
                requireSameSource(payment, source);
            }
            return new Submission(payment, existing);
        }
        scope.requireActive();
        requireApprovedSource(source);
        if (!request.getVersion().equals(source.version())
                || (payment != null && !RESUBMITTABLE.contains(payment.getStatus()))) {
            throw new BusinessException(409, "项目原单版本已改变或存在有效付款申请");
        }
        FinLedger ledger = ledger(tenantId, source, null);
        bankAccounts.require(tenantId, ledger.getId(), accountCode);
        verifyAccrual(tenantId, document, source, ledger.getId(), false);

        FinPaymentApproval approval = new FinPaymentApproval();
        approval.setTenantId(tenantId);
        approval.setDocumentType(document.name());
        approval.setDocumentId(id);
        approval.setDocumentVersion(source.version());
        approval.setActionId(request.getActionId());
        approval.setRequestId("PAY-" + UUID.randomUUID());
        approval.setModelVersionId(modelId);
        approval.setApplicantUserId(actor.userId());
        approval.setApplicantName(actor.username());
        approval.setLegalEntityId(scope.legalEntityId());
        approval.setLegalEntityCode(source.legalEntityCode());
        approval.setLedgerId(ledger.getId());
        approval.setCurrencyCode(source.currencyCode());
        approval.setAmount(source.amount());
        approval.setBankAccountCode(accountCode);
        approval.setResult(PENDING);
        PaymentApprovalIntent intent = FixedPaymentWorkflow.intent(approval);
        approval.setSnapshotHash(intent.checkedHash(BUSINESS, intent.businessKey()));
        approvals.insert(approval);

        if (payment == null) {
            payment = new FinProjectPayment();
            payment.setTenantId(tenantId);
            payment.setDocumentType(document.name());
            payment.setDocumentId(id);
            payment.setProjectId(source.projectId());
            payment.setLegalEntityCode(source.legalEntityCode());
            payment.setApplicantUserId(actor.userId());
            payment.setCurrencyCode(source.currencyCode());
        }
        payment.setDocumentVersion(source.version());
        payment.setLedgerId(ledger.getId());
        payment.setBusinessApprovalRef(source.businessApprovalRef());
        payment.setAccrualVoucherId(source.accrualVoucherId());
        payment.setAdvanceId(source.advanceId());
        payment.setWriteOffAmount(source.writeOff());
        payment.setAmount(source.amount());
        payment.setBankAccountCode(accountCode);
        payment.setWorkflowRequestId(approval.getRequestId());
        payment.setStatus(PENDING_APPROVAL);
        if (payment.getId() == null) {
            payments.insert(payment);
        } else {
            save(payment);
        }
        recordAfterCommit(document.name(), PENDING_APPROVAL);
        return new Submission(payment, approval);
    }

    private FinProjectPayment recordStart(Long tenantId, PaymentDocument document, Long id, String requestId,
                                          FixedPaymentWorkflow.StartOutcome outcome) {
        source(tenantId, document, id, true);
        FinProjectPayment payment = payment(tenantId, document, id, true);
        if (!requestId.equals(payment.getWorkflowRequestId())) {
            return payment;
        }
        FinPaymentApproval approval = approvals.selectForUpdate(tenantId, requestId);
        if (approval.getProcessInstanceId() != null) {
            if (outcome.processInstanceId() != null && !approval.getProcessInstanceId().equals(outcome.processInstanceId())) {
                throw new BusinessException(409, "同一项目付款申请返回了不同流程实例");
            }
            return payment;
        }
        String status = outcome.failureCode() == null ? PENDING_APPROVAL : START_FAILED;
        if (!Objects.equals(outcome.failureCode(), approval.getLastStartErrorCode()) || outcome.processInstanceId() != null) {
            updateApproval(approval, outcome.processInstanceId(), outcome.failureCode(), PENDING, null, null);
        }
        if (!status.equals(payment.getStatus())) {
            payment.setStatus(status);
            save(payment);
            recordAfterCommit(document.name(), status);
        }
        if (outcome.failureCode() != null) {
            log.warn("项目付款审批启动待核对: tenantId={}, paymentId={}, requestId={}, code={}",
                    tenantId, payment.getId(), requestId, outcome.failureCode());
        }
        return payment;
    }

    private PaymentView execute(ServiceRequestIdentity actor, PaymentDocument document, Long id,
                                AdvancePayRequest request, ProjectPaymentAccess.Scope scope) {
        Long tenantId = actor.tenantId();
        Source source = source(tenantId, document, id, true);
        requireScope(scope, source);
        FinProjectPayment payment = payment(tenantId, document, id, true);
        String reference = request.getPaymentRef().strip();
        if (payment == null && document == PaymentDocument.PROJECT_ADVANCE && PAID_ADVANCE.contains(source.status())) {
            if (reference.equals(source.legacyPaymentRef()) && source.legacyCashVoucherId() != null
                    && (request.getAmount() == null || source.amount().compareTo(request.getAmount()) == 0)) {
                return null;
            }
            throw new BusinessException(409, "原借支已出账，请核对历史付款引用");
        }
        if (payment == null || (!APPROVED.equals(payment.getStatus()) && !CONFIRMED.equals(payment.getStatus()))) {
            throw new BusinessException(409, "项目原单须通过固定付款审批后才能出账");
        }
        if (CONFIRMED.equals(payment.getStatus())) {
            return replay(actor, request, payment, reference);
        }
        scope.requireActive();
        requireApprovedSource(source);
        requireSameSource(payment, source);
        FinPaymentApproval approval = approvals.selectForUpdate(tenantId, payment.getWorkflowRequestId());
        if (approval == null || !APPROVED.equals(approval.getResult()) || approval.getDecisionUserId() == null
                || !StringUtils.hasText(approval.getDecisionEventId()) || !scope.legalEntityId().equals(approval.getLegalEntityId())
                || !matchesApproval(approval, payment)) {
            throw new BusinessException(409, "项目付款须有与冻结快照一致的批准结果");
        }
        if (actor.userId().equals(approval.getApplicantUserId()) || actor.userId().equals(approval.getDecisionUserId())) {
            throw new BusinessException(403, "项目付款须由独立出纳执行");
        }
        if (!StringUtils.hasText(reference)) {
            throw new BusinessException(400, "请输入实际付款凭证或回单编号");
        }
        requireApprovedInputs(request, payment);
        FinLedger ledger = ledger(tenantId, source, payment.getLedgerId());
        bankAccounts.require(tenantId, ledger.getId(), payment.getBankAccountCode());
        LocalDate date = request.getPaymentDate() == null ? LocalDate.now() : request.getPaymentDate();
        LedgerDtos.VoucherView voucher = postCash(payment, document, source, ledger, date);
        verifyAccrual(tenantId, document, source, ledger.getId(), true);
        if (document == PaymentDocument.PROJECT_ADVANCE) {
            int changed = advances.update(null, new LambdaUpdateWrapper<FinAdvance>()
                    .eq(FinAdvance::getTenantId, tenantId).eq(FinAdvance::getId, id)
                    .eq(FinAdvance::getVersion, source.version()).eq(FinAdvance::getStatus, APPROVED)
                    .set(FinAdvance::getStatus, "PAID").set(FinAdvance::getPaymentRef, reference)
                    .set(FinAdvance::getVoucherId, voucher.getId()).set(FinAdvance::getPeriod, YearMonth.from(date).toString())
                    .set(FinAdvance::getUpdateBy, actor.username()).setSql("version = version + 1"));
            if (changed != 1) {
                throw new BusinessException(409, "借支状态更新冲突");
            }
        }
        FinBankOutflow cash = new FinBankOutflow();
        cash.setTenantId(tenantId);
        cash.setLedgerId(ledger.getId());
        cash.setPaymentId(payment.getId());
        cash.setPaymentSource(FinBankOutflow.PROJECT_PAYMENT);
        cash.setAmount(payment.getAmount());
        cash.setCurrencyCode(payment.getCurrencyCode());
        cash.setOutflowDate(date);
        cash.setReferenceNo(reference);
        cash.setStatus("POSTED");
        cash.setVoucherId(voucher.getId());
        cash.setVersion(0);
        cash.setDeleted(0);
        cash.setCreateBy(actor.username());
        cash.setUpdateBy(actor.username());
        outflows.insert(cash);
        payment.setStatus(CONFIRMED);
        payment.setExecutionActionId(request.getActionId());
        payment.setCashierUserId(actor.userId());
        payment.setCashVoucherId(voucher.getId());
        payment.setBankOutflowId(cash.getId());
        save(payment);
        recordAfterCommit(document.name(), CONFIRMED);
        return view(payment, approval);
    }

    private PaymentView replay(ServiceRequestIdentity actor, AdvancePayRequest request,
                               FinProjectPayment payment, String reference) {
        if (!actor.userId().equals(payment.getCashierUserId())) {
            throw new BusinessException(403, "仅原执行出纳可重试项目付款");
        }
        requireApprovedInputs(request, payment);
        FinBankOutflow outflow = outflow(payment);
        if (outflow == null || !request.getActionId().equals(payment.getExecutionActionId())
                || !reference.equals(outflow.getReferenceNo())
                || (request.getPaymentDate() != null && !request.getPaymentDate().equals(outflow.getOutflowDate()))) {
            throw new BusinessException(409, "原出纳动作已绑定回单、日期与账户");
        }
        return view(payment, null);
    }

    private void requireApprovedInputs(AdvancePayRequest request, FinProjectPayment payment) {
        if ((request.getAmount() != null && payment.getAmount().compareTo(request.getAmount()) != 0)
                || (request.getBankAccountCode() != null && !payment.getBankAccountCode().equals(request.getBankAccountCode().strip()))) {
            throw new BusinessException(409, "执行金额或银行科目与批准的项目付款不一致");
        }
    }

    private LedgerDtos.VoucherView postCash(FinProjectPayment payment, PaymentDocument document, Source source,
                                            FinLedger ledger, LocalDate date) {
        boolean advance = document == PaymentDocument.PROJECT_ADVANCE;
        LedgerDtos.PostingRequest posting = new LedgerDtos.PostingRequest();
        posting.setLedgerCode(ledger.getLedgerCode());
        posting.setLegalEntityCode(payment.getLegalEntityCode());
        posting.setSourceDomain(document.name());
        posting.setSourceActionId(source.sourceActionId() + ":PAY");
        posting.setPostingType(advance ? document.name() : "PROJECT_REIMBURSEMENT_PAYMENT");
        posting.setBusinessDate(date);
        posting.setCurrencyCode(payment.getCurrencyCode());
        posting.setMemo((advance ? "项目借支支付 " : "项目报销净额支付 ") + source.number());
        posting.setLines(List.of(cashLine(payment, advance ? "1222" : "2211", true),
                cashLine(payment, payment.getBankAccountCode(), false)));
        return postingService.post(payment.getTenantId(), posting);
    }

    private LedgerDtos.PostingLine cashLine(FinProjectPayment payment, String account, boolean debit) {
        LedgerDtos.PostingLine line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        line.setSourceDocumentId(payment.getDocumentId().toString());
        line.setSourceLineId(payment.getId().toString());
        if (debit) {
            line.setDebit(payment.getAmount());
        } else {
            line.setCredit(payment.getAmount());
        }
        return line;
    }

    private void verifyAccrual(Long tenantId, PaymentDocument document, Source source, Long ledgerId, boolean lock) {
        if (document != PaymentDocument.PROJECT_REIMBURSEMENT) {
            return;
        }
        FinVoucher accrual = vouchers.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId).eq(FinVoucher::getId, source.accrualVoucherId())
                .eq(FinVoucher::getLedgerId, ledgerId).eq(FinVoucher::getSourceDomain, document.name())
                .eq(FinVoucher::getSourceActionId, source.sourceActionId() + ":POST")
                .eq(FinVoucher::getStatus, "POSTED").last(lock, "FOR UPDATE"));
        if (accrual == null || !source.currencyCode().equals(accrual.getCurrencyCode())
                || accrual.getTotalCredit().compareTo(source.amount().add(source.writeOff())) != 0) {
            throw new BusinessException(409, "报销须有同账簿且有效的核准凭证");
        }
        if (source.writeOff().signum() > 0) {
            FinAdvanceWriteOff written = writeOffs.selectOne(new LambdaQueryWrapper<FinAdvanceWriteOff>()
                    .eq(FinAdvanceWriteOff::getTenantId, tenantId).eq(FinAdvanceWriteOff::getReimbursementId, source.id())
                    .eq(FinAdvanceWriteOff::getAdvanceId, source.advanceId()).eq(FinAdvanceWriteOff::getVoucherId, accrual.getId())
                    .eq(FinAdvanceWriteOff::getStatus, "POSTED"));
            if (written == null || written.getAmount().compareTo(source.writeOff()) != 0) {
                throw new BusinessException(409, "报销核销与已核准金额不一致");
            }
        }
    }

    private ProjectPaymentAccess.Scope authorized(ServiceRequestIdentity actor, Source source) {
        ProjectPaymentAccess.Scope scope = projectAccess.require(actor, source.projectId());
        requireScope(scope, source);
        return scope;
    }

    private void requireScope(ProjectPaymentAccess.Scope scope, Source source) {
        if (!scope.projectId().equals(source.projectId()) || !scope.legalEntityCode().equals(source.legalEntityCode())
                || !scope.currencyCode().equals(source.currencyCode())) {
            throw new BusinessException(403, "原单与项目的法人或币种范围不一致");
        }
    }

    private void requireApprovedSource(Source source) {
        if (!APPROVED.equals(source.status()) || !StringUtils.hasText(source.businessApprovalRef())) {
            throw new BusinessException(409, "项目原单须先经过业务核准");
        }
        if (source.amount().signum() <= 0) {
            throw new BusinessException(409, "原单没有需要出账的净额");
        }
    }

    private void requireSameSource(FinProjectPayment payment, Source source) {
        if (!payment.getDocumentVersion().equals(source.version()) || !payment.getProjectId().equals(source.projectId())
                || !payment.getLegalEntityCode().equals(source.legalEntityCode()) || !payment.getApplicantUserId().equals(source.applicantId())
                || !payment.getCurrencyCode().equals(source.currencyCode()) || payment.getAmount().compareTo(source.amount()) != 0
                || payment.getWriteOffAmount().compareTo(source.writeOff()) != 0
                || !Objects.equals(payment.getAdvanceId(), source.advanceId())
                || !Objects.equals(payment.getAccrualVoucherId(), source.accrualVoucherId())
                || !payment.getBusinessApprovalRef().equals(source.businessApprovalRef())) {
            throw new BusinessException(409, "项目原单与冻结的付款内容不符");
        }
    }

    private boolean matchesApproval(FinPaymentApproval approval, FinProjectPayment payment) {
        return payment.getDocumentType().equals(approval.getDocumentType()) && payment.getDocumentId().equals(approval.getDocumentId())
                && payment.getDocumentVersion().equals(approval.getDocumentVersion()) && payment.getLedgerId().equals(approval.getLedgerId())
                && payment.getApplicantUserId().equals(approval.getApplicantUserId())
                && payment.getLegalEntityCode().equals(approval.getLegalEntityCode())
                && payment.getCurrencyCode().equals(approval.getCurrencyCode()) && payment.getAmount().compareTo(approval.getAmount()) == 0
                && payment.getBankAccountCode().equals(approval.getBankAccountCode());
    }

    private void verifyReceipt(WorkflowStartClient.ProcessCompletedEvent event, PaymentApprovalIntent.Receipt receipt,
                               FinPaymentApproval approval, FinProjectPayment payment) {
        if (approval == null || !matchesApproval(approval, payment)
                || !FixedPaymentWorkflow.intent(approval).businessKey().equals(event.getBusinessKey())
                || !approval.getModelVersionId().equals(receipt.modelVersionId())
                || !approval.getApplicantUserId().equals(receipt.applicantUserId())
                || !approval.getSnapshotHash().equals(receipt.snapshotHash())
                || (approval.getProcessInstanceId() != null && !approval.getProcessInstanceId().equals(event.getProcessInstanceId()))
                || ("CANCELLED".equals(event.getResult()) != receipt.actorUserId().equals(approval.getApplicantUserId()))) {
            throw new BusinessException(409, "项目付款审批回执与版本、人员或业务键不符");
        }
    }

    private void updateApproval(FinPaymentApproval approval, String instance, Integer failure, String result, Long actor, String eventId) {
        int updated = approvals.update(null, new LambdaUpdateWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, approval.getTenantId()).eq(FinPaymentApproval::getId, approval.getId())
                .set(FinPaymentApproval::getProcessInstanceId, instance).set(FinPaymentApproval::getLastStartErrorCode, failure)
                .set(FinPaymentApproval::getResult, result).set(FinPaymentApproval::getDecisionUserId, actor)
                .set(FinPaymentApproval::getDecisionEventId, eventId));
        if (updated != 1) {
            throw new BusinessException(409, "项目付款审批状态更新冲突");
        }
    }

    private void save(FinProjectPayment payment) {
        if (payments.updateById(payment) != 1) {
            throw new BusinessException(409, "项目付款状态更新冲突");
        }
    }

    private FinLedger ledger(Long tenantId, Source source, Long ledgerId) {
        FinLedger ledger = ledgers.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId).eq(FinLedger::getLegalEntityCode, source.legalEntityCode())
                .eq(FinLedger::getBaseCurrency, source.currencyCode()).eq(FinLedger::getStatus, 1)
                .eq(ledgerId != null, FinLedger::getId, ledgerId).orderByAsc(FinLedger::getId).last("LIMIT 1"));
        if (ledger == null) {
            throw new BusinessException(409, "项目付款的同法人本位币账簿不存在或已停用");
        }
        return ledger;
    }

    private Source source(Long tenantId, PaymentDocument document, Long id, boolean lock) {
        if (document == PaymentDocument.PROJECT_ADVANCE) {
            FinAdvance row = advances.selectOne(new LambdaQueryWrapper<FinAdvance>()
                    .eq(FinAdvance::getTenantId, tenantId).eq(FinAdvance::getId, id).last(lock, "FOR UPDATE"));
            if (row == null) {
                throw new BusinessException(404, "项目借支不存在");
            }
            return new Source(id, row.getVersion(), row.getProjectId(), row.getLegalEntityCode(), row.getCurrencyCode(),
                    row.getApplicantUserId(), row.getStatus(), row.getApprovalRef(), row.getAmount(), null,
                    BigDecimal.ZERO.setScale(2), null, row.getSourceActionId(), row.getAdvanceNo(), row.getVoucherId(), row.getPaymentRef());
        }
        FinReimbursement row = reimbursements.selectOne(new LambdaQueryWrapper<FinReimbursement>()
                .eq(FinReimbursement::getTenantId, tenantId).eq(FinReimbursement::getId, id).last(lock, "FOR UPDATE"));
        if (row == null) {
            throw new BusinessException(404, "项目报销不存在");
        }
        return new Source(id, row.getVersion(), row.getProjectId(), row.getLegalEntityCode(), row.getCurrencyCode(),
                row.getApplicantUserId(), row.getStatus(), row.getApprovalRef(), row.getPayableAmount(), row.getAdvanceId(),
                row.getWriteOffAmount(), row.getVoucherId(), row.getSourceActionId(), row.getReimbursementNo(), null, null);
    }

    private FinProjectPayment payment(Long tenantId, PaymentDocument document, Long id, boolean lock) {
        return payments.selectOne(new LambdaQueryWrapper<FinProjectPayment>()
                .eq(FinProjectPayment::getTenantId, tenantId).eq(FinProjectPayment::getDocumentType, document.name())
                .eq(FinProjectPayment::getDocumentId, id).last(lock, "FOR UPDATE"));
    }

    private FinProjectPayment paymentByRequest(Long tenantId, String requestId) {
        return payments.selectOne(new LambdaQueryWrapper<FinProjectPayment>()
                .eq(FinProjectPayment::getTenantId, tenantId).eq(FinProjectPayment::getWorkflowRequestId, requestId));
    }

    private FinPaymentApproval findAction(Long tenantId, PaymentDocument document, Long id, String action) {
        return approvals.selectOne(new LambdaQueryWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, tenantId).eq(FinPaymentApproval::getDocumentType, document.name())
                .eq(FinPaymentApproval::getDocumentId, id).eq(FinPaymentApproval::getActionId, action));
    }

    private FinBankOutflow outflow(FinProjectPayment payment) {
        if (payment.getBankOutflowId() == null) {
            return null;
        }
        return outflows.selectOne(new LambdaQueryWrapper<FinBankOutflow>().eq(FinBankOutflow::getTenantId, payment.getTenantId())
                .eq(FinBankOutflow::getId, payment.getBankOutflowId()).eq(FinBankOutflow::getPaymentId, payment.getId())
                .eq(FinBankOutflow::getPaymentSource, FinBankOutflow.PROJECT_PAYMENT));
    }

    private PaymentView view(FinProjectPayment payment, FinPaymentApproval known) {
        FinPaymentApproval approval = known == null ? approvals.selectOne(new LambdaQueryWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, payment.getTenantId())
                .eq(FinPaymentApproval::getRequestId, payment.getWorkflowRequestId())) : known;
        PaymentDtos.ApprovalView summary = approval == null ? null : new PaymentDtos.ApprovalView(
                approval.getRequestId(), approval.getActionId(), approval.getDocumentVersion(), approval.getModelVersionId(),
                approval.getProcessInstanceId(), approval.getDecisionUserId(), approval.getLastStartErrorCode());
        FinBankOutflow cash = outflow(payment);
        return new PaymentView(payment.getId(), payment.getDocumentType(), payment.getDocumentId(), payment.getDocumentVersion(),
                payment.getProjectId(), payment.getBusinessApprovalRef(), payment.getAdvanceId(), payment.getWriteOffAmount().toPlainString(),
                payment.getAccrualVoucherId(), payment.getCurrencyCode(), payment.getAmount().toPlainString(), payment.getBankAccountCode(),
                payment.getStatus(), payment.getApplicantUserId(), payment.getCashierUserId(), payment.getCashVoucherId(),
                payment.getBankOutflowId(), cash == null ? null : cash.getReferenceNo(),
                cash == null ? null : cash.getOutflowDate().toString(), summary);
    }

    private void recordAfterCommit(String type, String state) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                Metrics.counter("omni.finance.project.payment.transitions", "document_type", type.toLowerCase(Locale.ROOT),
                        "state", state.toLowerCase(Locale.ROOT)).increment();
            }
        });
    }

    private record Source(Long id, Integer version, Long projectId, String legalEntityCode, String currencyCode,
                          Long applicantId, String status, String businessApprovalRef, BigDecimal amount,
                          Long advanceId, BigDecimal writeOff, Long accrualVoucherId, String sourceActionId,
                          String number, Long legacyCashVoucherId, String legacyPaymentRef) {
    }

    private record Submission(FinProjectPayment payment, FinPaymentApproval approval) {
    }
}
