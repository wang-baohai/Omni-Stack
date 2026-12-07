package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.PaymentApprovalIntent;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.PaymentDtos;
import com.omni.finance.entity.FinApBalance;
import com.omni.finance.entity.FinPayment;
import com.omni.finance.entity.FinPaymentApproval;
import com.omni.finance.mapper.FinApBalanceMapper;
import com.omni.finance.mapper.FinPaymentApprovalMapper;
import com.omni.finance.mapper.FinPaymentMapper;
import com.omni.finance.service.SupplierPaymentApprovalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 供应商付款先提交本地冻结申请，再调用 Workflow。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SupplierPaymentApprovalServiceImpl implements SupplierPaymentApprovalService {

    private static final String DOCUMENT_TYPE = "SUPPLIER_PAYMENT";
    private static final String BUSINESS_TYPE = PaymentApprovalIntent.SUPPLIER;
    private static final String PENDING = "PENDING";
    private static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    private static final String START_FAILED = "START_FAILED";
    private static final Set<String> NEW_REQUEST_STATES = Set.of("APPLIED", "REJECTED", "CANCELLED", "FAILED");
    private static final Set<String> DECISIONS = Set.of("APPROVED", "REJECTED", "CANCELLED");

    private final FinPaymentMapper paymentMapper;
    private final FinPaymentApprovalMapper approvalMapper;
    private final PaymentBankAccount bankAccounts;
    private final FinApBalanceMapper apMapper;
    private final FixedPaymentWorkflow workflow;
    private final MasterFinancialAccessClient master;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    public FinPayment submit(Long tenantId, Long paymentId, PaymentDtos.SubmitRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        FinPayment existing = requirePayment(tenantId, paymentId, false);
        Long entityId = requireScope(tenantId, actor.userId(), existing.getLegalEntityCode());
        String bankAccountCode = request.getBankAccountCode().strip();
        FinPaymentApproval prior = findAction(tenantId, paymentId, request.getActionId());
        Long modelId = prior == null ? workflow.publishedModelId(tenantId) : prior.getModelVersionId();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Submission submission = transaction.execute(status -> freeze(
                tenantId, paymentId, actor, request, bankAccountCode, entityId, modelId));
        Objects.requireNonNull(submission);
        FinPaymentApproval approval = submission.approval();
        if (approval.getProcessInstanceId() != null || !PENDING.equals(approval.getResult())) {
            return submission.payment();
        }

        FixedPaymentWorkflow.StartOutcome started = workflow.start(approval, BUSINESS_TYPE,
                "供应商付款 " + approval.getDocumentId() + " · "
                        + approval.getCurrencyCode() + " " + approval.getAmount().toPlainString()
                        + " · 账单 " + approval.getInvoiceId() + " · 银行科目 " + approval.getBankAccountCode());
        if (started.failureCode() != null) {
            log.warn("供应商付款审批启动待核对: tenantId={}, paymentId={}, requestId={}, code={}",
                    tenantId, paymentId, approval.getRequestId(), started.failureCode());
        }
        return transaction.execute(status -> recordStart(tenantId, paymentId, approval.getRequestId(),
                started.processInstanceId(), started.failureCode()));
    }

    /** {@inheritDoc} */
    @Override
    public Long requireScope(Long tenantId, Long userId, String entityCode) {
        return master.requireScope(tenantId, userId, entityCode);
    }

    /** {@inheritDoc} */
    @Override
    public void requireExecution(FinPayment payment, Long cashierId, Long legalEntityId, String bankAccountCode) {
        if (!"APPROVED".equals(payment.getStatus()) || payment.getWorkflowRequestId() == null) {
            throw new BusinessException(409, "付款须经审批批准后确认执行");
        }
        FinPaymentApproval approval = approvalMapper.selectForUpdate(payment.getTenantId(), payment.getWorkflowRequestId());
        if (approval == null || !"APPROVED".equals(approval.getResult()) || approval.getDecisionUserId() == null
                || !StringUtils.hasText(approval.getDecisionEventId()) || !matchesPayment(approval, payment)
                || !legalEntityId.equals(approval.getLegalEntityId())
                || !approval.getBankAccountCode().equals(bankAccountCode)) {
            throw new BusinessException(409, "执行请求与已批准的付款快照不一致");
        }
        if (cashierId.equals(approval.getApplicantUserId()) || cashierId.equals(approval.getDecisionUserId())) {
            throw new BusinessException(403, "付款须由独立出纳执行");
        }
        bankAccounts.require(payment.getTenantId(), payment.getLedgerId(), bankAccountCode);
    }

    /** {@inheritDoc} */
    @Override
    public PaymentDtos.ApprovalView view(FinPayment payment) {
        if (!StringUtils.hasText(payment.getWorkflowRequestId())) {
            return null;
        }
        FinPaymentApproval approval = findRequest(payment.getTenantId(), payment.getWorkflowRequestId());
        if (approval == null || !payment.getId().equals(approval.getDocumentId())) {
            return null;
        }
        return new PaymentDtos.ApprovalView(approval.getRequestId(), approval.getActionId(),
                approval.getDocumentVersion(), approval.getModelVersionId(), approval.getProcessInstanceId(),
                approval.getDecisionUserId(), approval.getLastStartErrorCode());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void complete(WorkflowStartClient.ProcessCompletedEvent event) {
        PaymentApprovalIntent.Receipt receipt = event.getPaymentApproval();
        if (!"workflow.process.completed.v1".equals(event.getEventType())
                || !"omni-workflow".equals(event.getProducer()) || !BUSINESS_TYPE.equals(event.getBusinessType())
                || event.getTenantId() == null || event.getTenantId() <= 0 || receipt == null
                || !StringUtils.hasText(receipt.requestId()) || receipt.actorUserId() == null
                || receipt.actorUserId() <= 0 || !StringUtils.hasText(event.getProcessInstanceId())
                || !StringUtils.hasText(event.getEventId()) || event.getResult() == null
                || !DECISIONS.contains(event.getResult())) {
            throw new BusinessException(409, "供应商付款审批回执不完整或来源不符");
        }
        Long tenantId = event.getTenantId();
        FinPaymentApproval known = findRequest(tenantId, receipt.requestId());
        if (known == null) {
            log.info("忽略未登记的供应商付款审批回执: tenantId={}, requestId={}", tenantId, receipt.requestId());
            return;
        }
        FinPayment payment = requirePayment(tenantId, known.getDocumentId(), true);
        FinPaymentApproval approval = approvalMapper.selectForUpdate(tenantId, receipt.requestId());
        requireMatchingReceipt(event, receipt, approval);
        if (!approval.getRequestId().equals(payment.getWorkflowRequestId())) {
            return;
        }
        if (!PENDING.equals(approval.getResult())) {
            if (event.getEventId().equals(approval.getDecisionEventId())
                    && event.getResult().equals(approval.getResult())
                    && receipt.actorUserId().equals(approval.getDecisionUserId())) {
                log.info("供应商付款已复用审批回执: tenantId={}, requestId={}, eventId={}",
                        tenantId, approval.getRequestId(), event.getEventId());
                return;
            }
            throw new BusinessException(409, "供应商付款已有不同的完成回执");
        }
        if ((!PENDING_APPROVAL.equals(payment.getStatus()) && !START_FAILED.equals(payment.getStatus()))
                || !matchesPayment(approval, payment)) {
            throw new BusinessException(409, "付款状态或快照与审批回执不符");
        }
        int written = approvalMapper.update(null, new LambdaUpdateWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, tenantId)
                .eq(FinPaymentApproval::getId, approval.getId())
                .set(FinPaymentApproval::getProcessInstanceId, event.getProcessInstanceId())
                .set(FinPaymentApproval::getResult, event.getResult())
                .set(FinPaymentApproval::getDecisionUserId, receipt.actorUserId())
                .set(FinPaymentApproval::getDecisionEventId, event.getEventId())
                .set(FinPaymentApproval::getLastStartErrorCode, null));
        if (written != 1) {
            throw new BusinessException(409, "付款审批回执更新冲突");
        }
        payment.setStatus(event.getResult());
        savePayment(payment);
        SupplierPaymentMetrics.recordAfterCommit(event.getResult());
    }

    private Submission freeze(Long tenantId, Long id, ServiceRequestIdentity actor, PaymentDtos.SubmitRequest request,
                              String bankAccountCode, Long legalEntityId, Long modelId) {
        FinPayment payment = requirePayment(tenantId, id, true);
        if (payment.getApplicantUserId() != null && !actor.userId().equals(payment.getApplicantUserId())) {
            throw new BusinessException(403, "仅原申请人可提交或续接付款审批");
        }
        FinPaymentApproval existing = findAction(tenantId, id, request.getActionId());
        if (existing != null) {
            if (!existing.getRequestId().equals(payment.getWorkflowRequestId())
                    || !request.getVersion().equals(existing.getDocumentVersion())
                    || !bankAccountCode.equals(existing.getBankAccountCode())
                    || !legalEntityId.equals(existing.getLegalEntityId()) || !matchesPayment(existing, payment)) {
                throw new BusinessException(409, "原申请动作与当前付款快照不一致");
            }
            return new Submission(payment, existing);
        }
        if (!NEW_REQUEST_STATES.contains(payment.getStatus()) || !request.getVersion().equals(payment.getVersion())) {
            throw new BusinessException(409, "付款状态或版本已改变，请读取当前申请");
        }
        bankAccounts.require(payment.getTenantId(), payment.getLedgerId(), bankAccountCode);
        FinApBalance ap = apMapper.selectOne(new LambdaQueryWrapper<FinApBalance>()
                .eq(FinApBalance::getTenantId, tenantId).eq(FinApBalance::getInvoiceId, payment.getInvoiceId()));
        if (ap == null || !ap.getLedgerId().equals(payment.getLedgerId())
                || !ap.getSupplierId().equals(payment.getSupplierId())
                || !ap.getCurrencyCode().equals(payment.getCurrencyCode())
                || !"OPEN".equals(ap.getStatus()) || ap.getOutstandingAmount().compareTo(payment.getAmount()) < 0) {
            throw new BusinessException(409, "付款与当前未清应付不符");
        }
        FinPaymentApproval approval = new FinPaymentApproval();
        approval.setTenantId(tenantId);
        approval.setDocumentType(DOCUMENT_TYPE);
        approval.setDocumentId(id);
        approval.setDocumentVersion(payment.getVersion());
        approval.setActionId(request.getActionId());
        approval.setRequestId("PAY-" + UUID.randomUUID());
        approval.setModelVersionId(modelId);
        approval.setApplicantUserId(actor.userId());
        approval.setApplicantName(actor.username());
        approval.setLegalEntityId(legalEntityId);
        approval.setLegalEntityCode(payment.getLegalEntityCode());
        approval.setLedgerId(payment.getLedgerId());
        approval.setCurrencyCode(payment.getCurrencyCode());
        approval.setAmount(payment.getAmount());
        approval.setInvoiceId(payment.getInvoiceId());
        approval.setSupplierId(payment.getSupplierId());
        approval.setBankAccountCode(bankAccountCode);
        PaymentApprovalIntent intent = FixedPaymentWorkflow.intent(approval);
        approval.setSnapshotHash(intent.checkedHash(BUSINESS_TYPE, intent.businessKey()));
        approval.setResult(PENDING);
        approval.setCreateBy(actor.username());
        approval.setUpdateBy(actor.username());
        approvalMapper.insert(approval);
        payment.setApplicantUserId(actor.userId());
        payment.setWorkflowRequestId(approval.getRequestId());
        payment.setBankAccountCode(bankAccountCode);
        payment.setStatus(PENDING_APPROVAL);
        savePayment(payment);
        SupplierPaymentMetrics.recordAfterCommit(PENDING_APPROVAL);
        return new Submission(payment, approval);
    }

    private FinPayment recordStart(Long tenantId, Long paymentId, String requestId, String instance, Integer error) {
        FinPayment payment = requirePayment(tenantId, paymentId, true);
        FinPaymentApproval approval = approvalMapper.selectForUpdate(tenantId, requestId);
        if (approval == null || !requestId.equals(payment.getWorkflowRequestId())) {
            return payment;
        }
        if (approval.getProcessInstanceId() != null) {
            if (instance != null && !instance.equals(approval.getProcessInstanceId())) {
                throw new BusinessException(409, "同一付款申请返回了不同流程实例");
            }
            return payment;
        }
        int written = approvalMapper.update(null, new LambdaUpdateWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, tenantId)
                .eq(FinPaymentApproval::getId, approval.getId())
                .set(FinPaymentApproval::getProcessInstanceId, instance)
                .set(FinPaymentApproval::getLastStartErrorCode, error));
        if (written != 1) {
            throw new BusinessException(409, "付款审批启动记录更新冲突");
        }
        String status = error == null ? PENDING_APPROVAL : START_FAILED;
        if (!status.equals(payment.getStatus())) {
            payment.setStatus(status);
            savePayment(payment);
            SupplierPaymentMetrics.recordAfterCommit(status);
        }
        return payment;
    }

    private void requireMatchingReceipt(WorkflowStartClient.ProcessCompletedEvent event,
                                        PaymentApprovalIntent.Receipt receipt, FinPaymentApproval approval) {
        if (approval == null || !FixedPaymentWorkflow.intent(approval).businessKey().equals(event.getBusinessKey())
                || !approval.getModelVersionId().equals(receipt.modelVersionId())
                || !approval.getApplicantUserId().equals(receipt.applicantUserId())
                || !approval.getSnapshotHash().equals(receipt.snapshotHash())
                || (approval.getProcessInstanceId() != null
                && !approval.getProcessInstanceId().equals(event.getProcessInstanceId()))
                || ("CANCELLED".equals(event.getResult()) != receipt.actorUserId().equals(approval.getApplicantUserId()))) {
            throw new BusinessException(409, "付款审批回执的版本、人员或业务键不符");
        }
    }

    private boolean matchesPayment(FinPaymentApproval approval, FinPayment payment) {
        return DOCUMENT_TYPE.equals(approval.getDocumentType()) && payment.getId().equals(approval.getDocumentId())
                && Objects.equals(payment.getApplicantUserId(), approval.getApplicantUserId())
                && payment.getLedgerId().equals(approval.getLedgerId())
                && payment.getLegalEntityCode().equals(approval.getLegalEntityCode())
                && payment.getCurrencyCode().equals(approval.getCurrencyCode())
                && payment.getAmount().compareTo(approval.getAmount()) == 0
                && Objects.equals(payment.getBankAccountCode(), approval.getBankAccountCode())
                && payment.getInvoiceId().equals(approval.getInvoiceId())
                && payment.getSupplierId().equals(approval.getSupplierId());
    }

    private FinPayment requirePayment(Long tenantId, Long id, boolean lock) {
        FinPayment payment = lock ? paymentMapper.selectForUpdate(tenantId, id)
                : paymentMapper.selectOne(new LambdaQueryWrapper<FinPayment>()
                        .eq(FinPayment::getTenantId, tenantId).eq(FinPayment::getId, id));
        if (payment == null) {
            throw new BusinessException(404, "付款不存在");
        }
        return payment;
    }

    private FinPaymentApproval findAction(Long tenantId, Long id, String actionId) {
        return approvalMapper.selectOne(new LambdaQueryWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, tenantId).eq(FinPaymentApproval::getDocumentType, DOCUMENT_TYPE)
                .eq(FinPaymentApproval::getDocumentId, id).eq(FinPaymentApproval::getActionId, actionId));
    }

    private FinPaymentApproval findRequest(Long tenantId, String requestId) {
        return approvalMapper.selectOne(new LambdaQueryWrapper<FinPaymentApproval>()
                .eq(FinPaymentApproval::getTenantId, tenantId).eq(FinPaymentApproval::getDocumentType, DOCUMENT_TYPE)
                .eq(FinPaymentApproval::getRequestId, requestId));
    }

    private void savePayment(FinPayment payment) {
        if (paymentMapper.updateById(payment) != 1) {
            throw new BusinessException(409, "付款状态更新冲突");
        }
    }

    private record Submission(FinPayment payment, FinPaymentApproval approval) {
    }
}
