package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.StocktakeResolutionIntent;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.MasterFinancialAccessClient;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.LedgerDtos;
import com.omni.finance.dto.StocktakeResolutionDtos;
import com.omni.finance.entity.FinLedger;
import com.omni.finance.entity.FinPeriod;
import com.omni.finance.entity.FinStocktakePending;
import com.omni.finance.entity.FinStocktakeResolution;
import com.omni.finance.entity.FinVoucher;
import com.omni.finance.mapper.FinLedgerMapper;
import com.omni.finance.mapper.FinPeriodMapper;
import com.omni.finance.mapper.FinStocktakePendingMapper;
import com.omni.finance.mapper.FinStocktakeResolutionMapper;
import com.omni.finance.mapper.FinStocktakeResolutionRuleMapper;
import com.omni.finance.mapper.FinVoucherMapper;
import com.omni.finance.service.LedgerPostingService;
import com.omni.finance.service.StocktakeResolutionService;
import feign.FeignException;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 冻结原因责任审批，处理可信回执，在独立账务事务中重分类。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StocktakeResolutionServiceImpl implements StocktakeResolutionService {

    private static final String BUSINESS_TYPE = StocktakeResolutionIntent.BUSINESS_TYPE;
    private static final String STARTING = "STARTING";
    private static final String START_FAILED = "START_FAILED";
    private static final String IN_REVIEW = "IN_REVIEW";
    private static final String APPROVED = "APPROVED";
    private static final String POSTING_FAILED = "POSTING_FAILED";
    private static final String POSTED = "POSTED";
    private static final Set<String> TERMINAL_REVIEWS = Set.of("REJECTED", "CANCELLED", POSTING_FAILED);
    private static final Set<String> DECISIONS = Set.of(APPROVED, "REJECTED", "CANCELLED");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinStocktakePendingMapper pendingMapper;
    private final FinStocktakeResolutionMapper resolutionMapper;
    private final FinStocktakeResolutionRuleMapper ruleMapper;
    private final FinLedgerMapper ledgerMapper;
    private final FinPeriodMapper periodMapper;
    private final FinVoucherMapper voucherMapper;
    private final LedgerPostingService posting;
    private final WorkflowStartClient workflow;
    private final MasterFinancialAccessClient master;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper json;

    /** {@inheritDoc} */
    @Override
    public StocktakeResolutionDtos.View current(ServiceRequestIdentity actor, Long pendingId) {
        return view(active(authorized(actor, pendingId).pending()));
    }

    /** {@inheritDoc} */
    @Override
    public List<StocktakeResolutionDtos.Reason> reasons(ServiceRequestIdentity actor, Long pendingId, LocalDate postingDate) {
        FinStocktakePending pending = authorized(actor, pendingId).pending();
        requireOpenProposal(pending, postingDate);
        return ruleMapper.applicable(actor.tenantId(), pending.getLedgerId(), pending.getDirection(), postingDate)
                .stream().map(rule -> new StocktakeResolutionDtos.Reason(rule.getReasonCode(), rule.getReasonName(),
                        rule.getOffsetAccountCode(), ruleVersion(rule))).toList();
    }

    /** {@inheritDoc} */
    @Override
    public StocktakeResolutionDtos.View submit(ServiceRequestIdentity actor, Long pendingId, StocktakeResolutionDtos.Submit request) {
        Access access = authorized(actor, pendingId);
        FinStocktakeResolution existing = findAction(actor.tenantId(), pendingId, request.actionId());
        Long modelId = existing == null ? currentModel(actor.tenantId()) : existing.getModelVersionId();
        FinStocktakeResolution resolution = transact(status -> freeze(actor, access, request, modelId));
        return view(startIfNeeded(resolution));
    }

    /** {@inheritDoc} */
    @Override
    public StocktakeResolutionDtos.View retry(ServiceRequestIdentity actor, Long pendingId, String actionId) {
        FinStocktakePending pending = authorized(actor, pendingId).pending();
        FinStocktakeResolution resolution = findAction(actor.tenantId(), pendingId, actionId);
        if (resolution == null || !resolution.getId().equals(pending.getActiveResolutionId())) {
            throw new BusinessException(404, "在办盘点处置申请不存在");
        }
        requireApplicant(actor, resolution);
        if (APPROVED.equals(resolution.getStatus()) || POSTING_FAILED.equals(resolution.getStatus())) {
            return view(attemptPosting(resolution));
        }
        return view(startIfNeeded(resolution));
    }

    /** {@inheritDoc} */
    @Override
    public void complete(StocktakeResolutionDtos.Completion event) {
        StocktakeResolutionIntent.Receipt receipt = requireReceipt(event);
        FinStocktakeResolution known = resolutionMapper.selectOne(new LambdaQueryWrapper<FinStocktakeResolution>()
                .eq(FinStocktakeResolution::getTenantId, event.tenantId())
                .eq(FinStocktakeResolution::getRequestId, receipt.requestId()));
        if (known == null) {
            throw new BusinessException(409, "盘点审批回执对应的申请不存在");
        }
        FinStocktakeResolution decided = transact(status -> {
            FinStocktakePending pending = pending(event.tenantId(), known.getPendingId(), true);
            FinStocktakeResolution resolution = resolution(pending, known.getId(), true);
            requireMatchingReceipt(event, receipt, resolution, pending);
            if (resolution.getEventId() != null) {
                return resolution;
            }
            if (!resolution.getId().equals(pending.getActiveResolutionId())) {
                throw new BusinessException(409, "盘点审批回执已不对应在办申请");
            }
            resolution.setEventId(event.eventId());
            resolution.setProcessInstanceId(event.processInstanceId());
            resolution.setDecisionResult(event.result());
            resolution.setDecisionTime(event.completedTime());
            resolution.setDecisionUserId(receipt.actorUserId());
            resolution.setStatus(event.result());
            save(resolution);
            return resolution;
        });
        if (APPROVED.equals(decided.getStatus())) {
            attemptPosting(decided);
        }
    }

    private FinStocktakeResolution freeze(ServiceRequestIdentity actor, Access access,
                                          StocktakeResolutionDtos.Submit request, Long modelId) {
        Long tenantId = actor.tenantId();
        FinStocktakePending pending = pending(tenantId, access.pending().getId(), true);
        FinStocktakeResolution existing = findAction(tenantId, pending.getId(), request.actionId());
        if (existing != null) {
            requireApplicant(actor, existing);
            StocktakeResolutionIntent intent = intent(existing);
            if (!Objects.equals(intent.pendingVersion(), request.version())
                    || !intent.reasonCode().equals(request.reasonCode()) || !intent.reason().equals(request.reason().trim())
                    || !intent.responsibility().equals(request.responsibility().trim())
                    || !intent.evidenceRef().equals(request.evidenceRef().trim())
                    || !intent.postingDate().equals(request.postingDate())) {
                throw new BusinessException(409, "同一盘点处置动作须沿用原申请内容");
            }
            return existing;
        }
        if (!"PENDING".equals(pending.getStatus()) || !Objects.equals(pending.getVersion(), request.version())) {
            throw new BusinessException(409, "盘点余额已变更，请核对首证和当前申请");
        }
        FinStocktakeResolution previous = active(pending);
        if (previous != null && !TERMINAL_REVIEWS.contains(previous.getStatus())) {
            throw new BusinessException(409, "已有在办盘点审批或已批准处置");
        }
        requireOpenProposal(pending, request.postingDate());
        FinStocktakeResolutionRuleMapper.Rule rule = rule(pending, request.postingDate(), request.reasonCode());
        StocktakeResolutionIntent intent = new StocktakeResolutionIntent(pending.getId(), pending.getVoucherId(),
                request.actionId(), pending.getVersion(), access.legalEntityId(), pending.getLegalEntityCode(),
                pending.getLedgerId(), pending.getCurrencyCode(), pending.getPendingAmount(), pending.getDirection(),
                pending.getSourceDocumentId(), pending.getConfirmedByUserId(), request.reasonCode(), request.reason().trim(),
                request.responsibility().trim(), request.evidenceRef().trim(), request.postingDate(),
                pending.getPendingAccountCode(), rule.getOffsetAccountCode(), ruleVersion(rule), rule.getApprovalRef());
        FinStocktakeResolution resolution = new FinStocktakeResolution();
        resolution.setTenantId(tenantId);
        resolution.setLedgerId(pending.getLedgerId());
        resolution.setPendingId(pending.getId());
        resolution.setActionId(request.actionId());
        resolution.setRequestId(UUID.randomUUID().toString());
        resolution.setBusinessKey(intent.businessKey());
        resolution.setModelVersionId(modelId);
        resolution.setApplicantUserId(actor.userId());
        resolution.setApplicantName(actor.username());
        resolution.setIntentHash(intent.checkedHash(BUSINESS_TYPE, intent.businessKey()));
        resolution.setIntentJson(writeIntent(intent));
        resolution.setStatus(STARTING);
        resolutionMapper.insert(resolution);
        pending.setActiveResolutionId(resolution.getId());
        save(pending);
        return resolution;
    }

    private FinStocktakeResolution startIfNeeded(FinStocktakeResolution resolution) {
        if (!STARTING.equals(resolution.getStatus()) && !START_FAILED.equals(resolution.getStatus())) {
            return resolution;
        }
        var request = new WorkflowStartClient.StartRequest();
        request.setRequestId(resolution.getRequestId());
        request.setTenantId(resolution.getTenantId());
        request.setModelVersionId(resolution.getModelVersionId());
        request.setBusinessType(BUSINESS_TYPE);
        request.setBusinessKey(resolution.getBusinessKey());
        request.setStartUserId(resolution.getApplicantUserId());
        request.setStartUserName(resolution.getApplicantName());
        StocktakeResolutionIntent intent = intent(resolution);
        request.setTitle("盘点处置 " + intent.sourceDocumentId() + " · " + intent.amount().toPlainString()
                + " " + intent.currencyCode() + " · " + intent.reasonCode());
        request.setStocktakeResolution(intent);
        R<WorkflowStartClient.StartResponse> response;
        try {
            response = workflow.start(resolution.getTenantId(), request);
        } catch (FeignException exception) {
            return recordStart(resolution, null, "启动结果待核对，请使用原申请重试");
        }
        var started = response == null ? null : response.getData();
        if (response == null || response.getCode() != 200 || started == null
                || !resolution.getRequestId().equals(started.getRequestId())
                || !resolution.getBusinessKey().equals(started.getBusinessKey())
                || !BUSINESS_TYPE.equals(started.getBusinessType()) || !hasText(started.getProcessInstanceId())) {
            String message = response != null && response.getCode() != 200
                    ? response.getMessage() : "流程启动结果待核对，请使用原申请重试";
            return recordStart(resolution, null, message);
        }
        return recordStart(resolution, started.getProcessInstanceId(), null);
    }

    private FinStocktakeResolution recordStart(FinStocktakeResolution snapshot, String instance, String failure) {
        return transact(status -> {
            FinStocktakePending pending = pending(snapshot.getTenantId(), snapshot.getPendingId(), true);
            FinStocktakeResolution row = resolution(pending, snapshot.getId(), true);
            if (instance != null && row.getProcessInstanceId() != null && !instance.equals(row.getProcessInstanceId())) {
                throw new BusinessException(409, "盘点处置流程实例与已保存的申请不一致");
            }
            if (!STARTING.equals(row.getStatus()) && !START_FAILED.equals(row.getStatus())) {
                return row;
            }
            row.setProcessInstanceId(instance);
            row.setStatus(instance == null ? START_FAILED : IN_REVIEW);
            row.setFailureMessage(limitFailure(failure));
            save(row);
            return row;
        });
    }

    private FinStocktakeResolution attemptPosting(FinStocktakeResolution snapshot) {
        try {
            PostingResult result = transact(status -> reclassify(snapshot));
            if (result.changed()) {
                Metrics.counter("omni.finance.stocktake.resolutions", "result", "posted").increment();
            }
            return result.resolution();
        } catch (BusinessException exception) {
            return recordPostingFailure(snapshot, exception);
        }
    }

    private PostingResult reclassify(FinStocktakeResolution snapshot) {
        Long tenantId = snapshot.getTenantId();
        StocktakeResolutionIntent intent = intent(snapshot);
        FinPeriod period = periodMapper.lockByDate(tenantId, intent.ledgerId(), intent.postingDate());
        FinStocktakePending pending = pending(tenantId, snapshot.getPendingId(), true);
        FinStocktakeResolution resolution = resolution(pending, snapshot.getId(), true);
        if (POSTED.equals(resolution.getStatus()) || !resolution.getId().equals(pending.getActiveResolutionId())) {
            return new PostingResult(resolution, false);
        }
        if (period == null || !"OPEN".equals(period.getStatus())) {
            throw new BusinessException(409, "会计期间未开放或已锁定");
        }
        if (!APPROVED.equals(resolution.getDecisionResult()) || resolution.getDecisionUserId() == null
                || !"PENDING".equals(pending.getStatus()) || pending.getResolutionVoucherId() != null
                || pending.getVersion() != intent.pendingVersion() + 1
                || pending.getPendingAmount().compareTo(intent.amount()) != 0
                || !pending.getVoucherId().equals(intent.firstVoucherId())) {
            throw new BusinessException(409, "审批结果与盘点首证、待处理金额或在办版本不匹配");
        }
        FinVoucher first = voucherMapper.selectOne(new LambdaQueryWrapper<FinVoucher>()
                .eq(FinVoucher::getTenantId, tenantId)
                .eq(FinVoucher::getLedgerId, pending.getLedgerId())
                .eq(FinVoucher::getId, pending.getVoucherId()).last("FOR UPDATE"));
        if (first == null || !"POSTED".equals(first.getStatus())
                || !LedgerPostingService.STOCKTAKE_PENDING.equals(first.getPostingType())
                || !"STOCKTAKE".equals(first.getSourceDomain())
                || !pending.getSourceActionId().equals(first.getSourceActionId())
                || first.getTotalDebit().compareTo(intent.amount()) != 0 || first.getTotalCredit().compareTo(intent.amount()) != 0) {
            throw new BusinessException(409, "盘点首证不存在、状态不符或金额发生变化");
        }
        FinStocktakeResolutionRuleMapper.Rule rule = rule(pending, intent.postingDate(), intent.reasonCode());
        if (!intent.ruleVersion().equals(ruleVersion(rule)) || !intent.offsetAccountCode().equals(rule.getOffsetAccountCode())
                || !intent.approvalRef().equals(rule.getApprovalRef())) {
            throw new BusinessException(409, "已批准的盘点处置规则发生变化，请以适用口径重新申请");
        }
        FinLedger ledger = ledger(tenantId, pending.getLedgerId());
        LedgerDtos.VoucherView voucher = posting.postStocktakeResolution(tenantId,
                reclassification(ledger, pending, resolution, intent), rule.getVersionNo());
        pending.setPendingAmount(BigDecimal.ZERO.setScale(2));
        pending.setStatus("RESOLVED");
        pending.setResolutionVoucherId(voucher.getId());
        pending.setResolutionDate(intent.postingDate());
        save(pending);
        resolution.setVoucherId(voucher.getId());
        resolution.setStatus(POSTED);
        resolution.setFailureMessage(null);
        save(resolution);
        return new PostingResult(resolution, true);
    }

    private FinStocktakeResolution recordPostingFailure(FinStocktakeResolution snapshot, BusinessException failure) {
        PostingResult result = transact(status -> {
            FinStocktakePending pending = pending(snapshot.getTenantId(), snapshot.getPendingId(), true);
            FinStocktakeResolution row = resolution(pending, snapshot.getId(), true);
            String detail = limitFailure(failure.getMessage());
            if (row.getId().equals(pending.getActiveResolutionId()) && APPROVED.equals(row.getDecisionResult())
                    && !POSTED.equals(row.getStatus())
                    && (!POSTING_FAILED.equals(row.getStatus()) || !Objects.equals(detail, row.getFailureMessage()))) {
                row.setStatus(POSTING_FAILED);
                row.setFailureMessage(detail);
                save(row);
                return new PostingResult(row, true);
            }
            return new PostingResult(row, false);
        });
        if (result.changed()) {
            FinStocktakeResolution row = result.resolution();
            log.warn("盘点次证待处理: tenantId={}, pendingId={}, requestId={}, code={}, reason={}",
                    row.getTenantId(), row.getPendingId(), row.getRequestId(), failure.getCode(), row.getFailureMessage());
            Metrics.counter("omni.finance.stocktake.resolutions", "result", "posting_failed").increment();
        }
        return result.resolution();
    }

    private LedgerDtos.PostingRequest reclassification(FinLedger ledger, FinStocktakePending pending,
                                                        FinStocktakeResolution resolution, StocktakeResolutionIntent intent) {
        var request = new LedgerDtos.PostingRequest();
        request.setLedgerCode(ledger.getLedgerCode());
        request.setLegalEntityCode(intent.legalEntityCode());
        request.setCurrencyCode(intent.currencyCode());
        request.setBusinessDate(intent.postingDate());
        request.setSourceDomain("STOCKTAKE");
        request.setSourceActionId(resolution.getBusinessKey());
        request.setPostingType(LedgerPostingService.STOCKTAKE_RESOLUTION);
        request.setMemo("盘点差异重分类，首证 " + intent.firstVoucherId() + "，审批 " + resolution.getProcessInstanceId());
        boolean gain = "GAIN".equals(intent.direction());
        request.setLines(List.of(
                line(pending, intent, gain ? intent.pendingAccountCode() : intent.offsetAccountCode(), true),
                line(pending, intent, gain ? intent.offsetAccountCode() : intent.pendingAccountCode(), false)));
        return request;
    }

    private LedgerDtos.PostingLine line(FinStocktakePending pending, StocktakeResolutionIntent intent,
                                       String account, boolean debit) {
        var line = new LedgerDtos.PostingLine();
        line.setAccountCode(account);
        if (debit) {
            line.setDebit(intent.amount());
        } else {
            line.setCredit(intent.amount());
        }
        line.setSourceDocumentId(intent.sourceDocumentId());
        line.setSourceLineId(pending.getStocktakeId().toString());
        line.setMemo(intent.reasonCode());
        return line;
    }

    private StocktakeResolutionIntent.Receipt requireReceipt(StocktakeResolutionDtos.Completion event) {
        var receipt = event.stocktakeResolution();
        if (!BUSINESS_TYPE.equals(event.businessType()) || !"omni-workflow".equals(event.producer())
                || !"workflow.process.completed.v1".equals(event.eventType())
                || event.tenantId() == null || event.tenantId() <= 0 || !hasText(event.eventId())
                || !hasText(event.processInstanceId()) || event.completedTime() == null
                || event.result() == null || !DECISIONS.contains(event.result())
                || receipt == null || !hasText(receipt.requestId())
                || receipt.actorUserId() == null || receipt.actorUserId() <= 0) {
            throw new BusinessException(400, "盘点处置完成回执缺少可信身份或审批结果");
        }
        return receipt;
    }

    private void requireMatchingReceipt(StocktakeResolutionDtos.Completion event, StocktakeResolutionIntent.Receipt receipt,
                                        FinStocktakeResolution resolution, FinStocktakePending pending) {
        boolean cancelled = "CANCELLED".equals(event.result());
        if (!resolution.getBusinessKey().equals(event.businessKey())
                || !resolution.getModelVersionId().equals(receipt.modelVersionId())
                || !resolution.getApplicantUserId().equals(receipt.applicantUserId())
                || !resolution.getIntentHash().equals(receipt.snapshotHash())
                || resolution.getProcessInstanceId() != null
                    && !resolution.getProcessInstanceId().equals(event.processInstanceId())
                || cancelled != receipt.actorUserId().equals(resolution.getApplicantUserId())
                || !cancelled && receipt.actorUserId().equals(pending.getConfirmedByUserId())
                || resolution.getEventId() != null && (!resolution.getEventId().equals(event.eventId())
                    || !resolution.getDecisionResult().equals(event.result())
                    || !resolution.getDecisionUserId().equals(receipt.actorUserId()))) {
            throw new BusinessException(409, "专用审批回执与已冻结的盘点处置不一致");
        }
    }

    private Long currentModel(Long tenantId) {
        try {
            var response = workflow.currentModel(tenantId, StocktakeResolutionIntent.MODEL_CATEGORY);
            var model = response == null ? null : response.getData();
            if (response == null || response.getCode() != 200 || model == null || model.id() == null
                    || !StocktakeResolutionIntent.MODEL_KEY.equals(model.modelKey())
                    || !StocktakeResolutionIntent.MODEL_CATEGORY.equals(model.category())
                    || !"PUBLISHED".equals(model.status())) {
                throw new BusinessException(409, "盘点处置审批模型未发布");
            }
            return model.id();
        } catch (FeignException exception) {
            throw new BusinessException(503, "盘点审批模型暂时无法核对");
        }
    }

    private Access authorized(ServiceRequestIdentity actor, Long pendingId) {
        FinStocktakePending pending = pending(actor.tenantId(), pendingId, false);
        return new Access(pending, master.requireScope(actor.tenantId(), actor.userId(), pending.getLegalEntityCode()));
    }

    private FinStocktakePending pending(Long tenantId, Long id, boolean lock) {
        FinStocktakePending row = pendingMapper.selectOne(new LambdaQueryWrapper<FinStocktakePending>()
                .eq(FinStocktakePending::getTenantId, tenantId)
                .eq(FinStocktakePending::getId, id).last(lock ? "FOR UPDATE" : "LIMIT 1"));
        if (row == null) {
            throw new BusinessException(404, "盘点待处理记录不存在");
        }
        return row;
    }

    private FinLedger ledger(Long tenantId, Long id) {
        FinLedger row = ledgerMapper.selectOne(new LambdaQueryWrapper<FinLedger>()
                .eq(FinLedger::getTenantId, tenantId).eq(FinLedger::getId, id).eq(FinLedger::getStatus, 1));
        if (row == null) {
            throw new BusinessException(409, "账簿不存在或已停用");
        }
        return row;
    }

    private FinStocktakeResolution active(FinStocktakePending row) {
        return row.getActiveResolutionId() == null ? null : resolution(row, row.getActiveResolutionId(), false);
    }

    private FinStocktakeResolution resolution(FinStocktakePending pending, Long id, boolean lock) {
        FinStocktakeResolution row = resolutionMapper.selectOne(new LambdaQueryWrapper<FinStocktakeResolution>()
                .eq(FinStocktakeResolution::getTenantId, pending.getTenantId())
                .eq(FinStocktakeResolution::getLedgerId, pending.getLedgerId())
                .eq(FinStocktakeResolution::getPendingId, pending.getId())
                .eq(FinStocktakeResolution::getId, id).last(lock ? "FOR UPDATE" : "LIMIT 1"));
        if (row == null) {
            throw new BusinessException(404, "盘点处置申请不存在");
        }
        return row;
    }

    private FinStocktakeResolution findAction(Long tenantId, Long pendingId, String actionId) {
        return resolutionMapper.selectOne(new LambdaQueryWrapper<FinStocktakeResolution>()
                .eq(FinStocktakeResolution::getTenantId, tenantId)
                .eq(FinStocktakeResolution::getPendingId, pendingId)
                .eq(FinStocktakeResolution::getActionId, actionId));
    }

    private void requireApplicant(ServiceRequestIdentity actor, FinStocktakeResolution row) {
        if (!actor.userId().equals(row.getApplicantUserId())) {
            throw new BusinessException(403, "只有原申请人可接续该处置");
        }
    }

    private void requireOpenProposal(FinStocktakePending pending, LocalDate date) {
        if (date == null || date.isBefore(pending.getBusinessDate()) || date.isAfter(LocalDate.now())) {
            throw new BusinessException(400, "处置日期须在盘点业务日至当前日期之间");
        }
        FinPeriod period = periodMapper.selectOne(new LambdaQueryWrapper<FinPeriod>()
                .eq(FinPeriod::getTenantId, pending.getTenantId())
                .eq(FinPeriod::getLedgerId, pending.getLedgerId())
                .le(FinPeriod::getStartDate, date).ge(FinPeriod::getEndDate, date)
                .orderByAsc(FinPeriod::getId).last("LIMIT 1"));
        if (period == null || !"OPEN".equals(period.getStatus())) {
            throw new BusinessException(409, "处置日期须位于开放会计期间");
        }
    }

    private FinStocktakeResolutionRuleMapper.Rule rule(FinStocktakePending pending, LocalDate date, String reasonCode) {
        return ruleMapper.applicable(pending.getTenantId(), pending.getLedgerId(), pending.getDirection(), date).stream()
                .filter(rule -> reasonCode.equals(rule.getReasonCode())).findFirst()
                .orElseThrow(() -> new BusinessException(409, "所选盘点原因缺少已启用的对应科目规则"));
    }

    private String ruleVersion(FinStocktakeResolutionRuleMapper.Rule rule) {
        return LedgerPostingService.STOCKTAKE_RESOLUTION_RULE + ":v" + rule.getVersionNo();
    }

    private StocktakeResolutionIntent intent(FinStocktakeResolution row) {
        try {
            StocktakeResolutionIntent intent = json.readValue(row.getIntentJson(), StocktakeResolutionIntent.class);
            if (!row.getIntentHash().equals(intent.checkedHash(BUSINESS_TYPE, row.getBusinessKey()))) {
                throw new IllegalStateException("盘点处置快照摘要不一致");
            }
            return intent;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("盘点处置快照无法读取", exception);
        }
    }

    private String writeIntent(StocktakeResolutionIntent intent) {
        try {
            return json.writeValueAsString(intent);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("盘点处置快照无法保存", exception);
        }
    }

    private StocktakeResolutionDtos.View view(FinStocktakeResolution row) {
        if (row == null) {
            return null;
        }
        StocktakeResolutionIntent intent = intent(row);
        return new StocktakeResolutionDtos.View(row.getId(), row.getActionId(), row.getRequestId(),
                row.getModelVersionId(), row.getProcessInstanceId(), row.getStatus(), intent.firstVoucherId(), row.getVoucherId(),
                intent.reasonCode(), intent.reason(), intent.responsibility(), intent.evidenceRef(), intent.postingDate(),
                intent.offsetAccountCode(), intent.ruleVersion(), row.getApplicantUserId(), row.getDecisionUserId(),
                row.getDecisionTime() == null ? null : row.getDecisionTime().format(DATE_TIME),
                POSTED.equals(row.getStatus()) || IN_REVIEW.equals(row.getStatus()) ? null : row.getFailureMessage());
    }

    private void save(FinStocktakeResolution row) {
        if (resolutionMapper.updateById(row) != 1) {
            throw new BusinessException(409, "盘点处置状态已变更");
        }
    }

    private <T> T transact(TransactionCallback<T> operation) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction.execute(operation);
    }

    private void save(FinStocktakePending row) {
        if (pendingMapper.updateById(row) != 1) {
            throw new BusinessException(409, "盘点待处理余额已变更");
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String limitFailure(String value) {
        return value == null ? null : value.substring(0, Math.min(500, value.length()));
    }

    private record Access(FinStocktakePending pending, Long legalEntityId) {
    }

    private record PostingResult(FinStocktakeResolution resolution, boolean changed) {
    }
}
