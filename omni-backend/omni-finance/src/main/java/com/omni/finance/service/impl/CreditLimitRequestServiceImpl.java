package com.omni.finance.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.finance.client.WorkflowStartClient;
import com.omni.finance.dto.CreditDtos;
import com.omni.finance.entity.FinCreditLimitRequest;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.entity.FinInboxEvent;
import com.omni.finance.mapper.FinCreditLimitRequestMapper;
import com.omni.finance.mapper.FinCreditPoolMapper;
import com.omni.finance.mapper.FinInboxEventMapper;
import com.omni.finance.security.FinanceSystemScope;
import com.omni.finance.service.CreditControlService;
import com.omni.finance.service.CreditLimitRequestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 信控额度/临时额度调整审批服务实现。
 * <p>提交阶段拆分为本地落库事务（DRAFT）与事务外 Workflow 发起，防止远端审批启动阻塞数据库锁
 * 或在未提交事务下被回调抢跑；完成阶段使用 {@code fin_inbox_event} 幂等去重并锁定申请单。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreditLimitRequestServiceImpl implements CreditLimitRequestService {

    private static final String BUSINESS_TYPE = "CREDIT_LIMIT_REQUEST";
    private static final String CATEGORY = "credit_limit";
    private static final String INBOX_CONSUMER = "finance-credit-limit-workflow";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FinCreditLimitRequestMapper requestMapper;
    private final FinCreditPoolMapper poolMapper;
    private final FinInboxEventMapper inboxEventMapper;
    private final CreditControlService creditControlService;
    private final WorkflowStartClient workflowStartClient;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:temp-limit")
    public CreditDtos.LimitRequestView submitTempLimit(CreditDtos.LimitAdjustRequest request) {
        return submitInternal(request);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:recharge")
    public CreditDtos.LimitRequestView submitRechargeLimit(CreditDtos.LimitAdjustRequest request) {
        return submitInternal(request);
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:manage")
    public CreditDtos.LimitRequestView submitManageLimit(CreditDtos.LimitAdjustRequest request) {
        return submitInternal(request);
    }

    /** {@inheritDoc} */
    @Override
    public CreditDtos.LimitRequestView submit(CreditDtos.LimitAdjustRequest request) {
        return submitInternal(request);
    }

    private CreditDtos.LimitRequestView submitInternal(CreditDtos.LimitAdjustRequest request) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        if ("TEMP_LIMIT".equals(request.getAdjustType())) {
            if (request.getExpireTime() == null || !request.getExpireTime().isAfter(LocalDateTime.now())) {
                throw new BusinessException(400, "临时额度必须填写晚于当前时间的到期时间");
            }
        }
        if (request.getDeltaAmount() == null && request.getTargetAmount() == null) {
            throw new BusinessException(400, "增量与目标金额不能同时为空");
        }
        String requestNo = StringUtils.hasText(request.getRequestNo())
                ? request.getRequestNo().trim()
                : "CLR-" + tenantId + "-" + UUID.randomUUID().toString().substring(0, 8);

        // TX1：校验资金池可见性并落盘 DRAFT（若重放已非 DRAFT 则直接返回）
        DraftPreparation prep = inNewTransaction(() -> prepareDraft(tenantId, identity, request, requestNo));
        if (prep.replayed()) {
            return toView(prep.entity());
        }

        FinCreditLimitRequest entity = prep.entity();
        FinCreditPool pool = prep.pool();
        // 事务外调用 Workflow 启动审批，避免长事务持锁及未提交不可见问题
        R<WorkflowStartClient.PublishedModel> published;
        try {
            published = workflowStartClient.currentModel(tenantId, CATEGORY);
        } catch (RuntimeException exception) {
            throw new BusinessException(503, "信控审批流程模型服务暂时不可用");
        }
        if (published == null || published.getCode() != 200 || published.getData() == null) {
            throw new BusinessException(409, "信控审批流程模型未发布");
        }
        WorkflowStartClient.StartRequest start = new WorkflowStartClient.StartRequest();
        start.setRequestId(entity.getWorkflowRequestId());
        start.setTenantId(tenantId);
        start.setModelVersionId(published.getData().id());
        start.setBusinessType(BUSINESS_TYPE);
        start.setBusinessKey(requestNo);
        start.setStartUserId(identity.userId());
        start.setStartUserName(identity.username());
        start.setTitle("信控额度调整 " + requestNo);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("requestNo", requestNo);
        variables.put("poolId", request.getPoolId());
        variables.put("legalEntityCode", pool.getLegalEntityCode());
        variables.put("adjustType", request.getAdjustType());
        variables.put("deltaAmount", request.getDeltaAmount() == null
                ? null : request.getDeltaAmount().toPlainString());
        variables.put("targetAmount", request.getTargetAmount() == null
                ? null : request.getTargetAmount().toPlainString());
        variables.put("expireTime", request.getExpireTime() == null
                ? null : request.getExpireTime().format(DATE_TIME));
        variables.put("requesterId", identity.userId());
        variables.put("requesterName", identity.username());
        start.setVariables(variables);
        R<WorkflowStartClient.StartResponse> response;
        try {
            response = workflowStartClient.start(tenantId, start);
        } catch (RuntimeException exception) {
            throw new BusinessException(503, "信控审批流程启动失败");
        }
        if (response == null || response.getCode() != 200 || response.getData() == null
                || !StringUtils.hasText(response.getData().getProcessInstanceId())) {
            throw new BusinessException(503, "信控审批流程启动失败");
        }
        String processInstanceId = response.getData().getProcessInstanceId();

        // TX2：推进申请单至 APPROVING 并绑定流程实例 ID（若回调已抢跑终态则按当前态返回）
        FinCreditLimitRequest updated = inNewTransaction(() -> markApproving(
                tenantId, entity.getId(), processInstanceId, identity.username()));
        return toView(updated);
    }

    private DraftPreparation prepareDraft(Long tenantId, ServiceRequestIdentity identity,
                                          CreditDtos.LimitAdjustRequest request, String requestNo) {
        FinCreditPool pool = poolMapper.selectOne(new LambdaQueryWrapper<FinCreditPool>()
                .eq(FinCreditPool::getTenantId, tenantId)
                .eq(FinCreditPool::getId, request.getPoolId())
                .eq(FinCreditPool::getStatus, 1)
                .last("LIMIT 1"));
        if (pool == null) {
            throw new BusinessException(404, "信控资金池不存在或无权访问");
        }
        FinCreditLimitRequest existing = requestMapper.selectOne(new LambdaQueryWrapper<FinCreditLimitRequest>()
                .eq(FinCreditLimitRequest::getTenantId, tenantId)
                .eq(FinCreditLimitRequest::getRequestNo, requestNo)
                .last("LIMIT 1"));
        if (existing != null) {
            if (!"DRAFT".equals(existing.getStatus())) {
                return new DraftPreparation(existing, pool, true);
            }
            if (!StringUtils.hasText(existing.getWorkflowRequestId())) {
                existing.setWorkflowRequestId("CLR-WF-" + tenantId + "-" + existing.getId());
                requestMapper.updateById(existing);
            }
            return new DraftPreparation(existing, pool, false);
        }
        ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
        FinCreditLimitRequest entity = new FinCreditLimitRequest();
        entity.setTenantId(tenantId);
        entity.setRequestNo(requestNo);
        entity.setPoolId(request.getPoolId());
        entity.setLegalEntityCode(pool.getLegalEntityCode());
        entity.setRequesterUserId(identity.userId());
        entity.setRequesterUnitId(scope == null ? null : scope.primaryUnitId());
        entity.setAdjustType(request.getAdjustType());
        entity.setDeltaAmount(request.getDeltaAmount());
        entity.setTargetAmount(request.getTargetAmount());
        entity.setExpireTime(request.getExpireTime());
        entity.setReason(request.getReason());
        entity.setStatus("DRAFT");
        entity.setWorkflowBusinessKey(requestNo);
        entity.setWorkflowRequestId("CLR-WF-" + tenantId + "-" + requestNo);
        entity.setCreateBy(identity.username());
        entity.setUpdateBy(identity.username());
        entity.setVersion(0);
        entity.setDeleted(0);
        requestMapper.insert(entity);
        return new DraftPreparation(entity, pool, false);
    }

    private FinCreditLimitRequest markApproving(Long tenantId, Long entityId,
                                                String processInstanceId, String username) {
        FinCreditLimitRequest locked = requestMapper.selectOne(new LambdaQueryWrapper<FinCreditLimitRequest>()
                .eq(FinCreditLimitRequest::getTenantId, tenantId)
                .eq(FinCreditLimitRequest::getId, entityId)
                .last("FOR UPDATE"));
        if (locked == null) {
            throw new BusinessException(404, "信控额度申请单不存在");
        }
        if ("DRAFT".equals(locked.getStatus())) {
            locked.setStatus("APPROVING");
            locked.setProcessInstanceId(processInstanceId);
            locked.setUpdateBy(username);
            locked.setUpdateTime(LocalDateTime.now());
            int rows = requestMapper.updateById(locked);
            if (rows != 1) {
                throw new BusinessException(409, "信控额度申请单并发冲突");
            }
        }
        return locked;
    }

    /** {@inheritDoc} */
    @Override
    @ServiceDataScope(permissionCode = "finance:credit:list")
    public List<CreditDtos.LimitRequestView> list(Long poolId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return requestMapper.selectList(new LambdaQueryWrapper<FinCreditLimitRequest>()
                        .eq(FinCreditLimitRequest::getTenantId, tenantId)
                        .eq(poolId != null, FinCreditLimitRequest::getPoolId, poolId)
                        .orderByDesc(FinCreditLimitRequest::getId)
                        .last("LIMIT 100"))
                .stream().map(this::toView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void complete(WorkflowStartClient.ProcessCompletedEvent event) {
        if (event == null || event.getTenantId() == null || event.getTenantId() <= 0
                || !StringUtils.hasText(event.getBusinessKey())) {
            throw new IllegalArgumentException("信控额度审批完成事件缺少必要字段");
        }
        Long tenantId = event.getTenantId();
        FinanceSystemScope.runAsSystem(tenantId, INBOX_CONSUMER, () -> {
            if (StringUtils.hasText(event.getEventId()) && inboxEventMapper != null) {
                if (isInboxProcessed(tenantId, event.getEventId())) {
                    return;
                }
                reserveInbox(event);
                if (isInboxProcessed(tenantId, event.getEventId())) {
                    return;
                }
            }
            FinCreditLimitRequest entity = requestMapper.selectOne(new LambdaQueryWrapper<FinCreditLimitRequest>()
                    .eq(FinCreditLimitRequest::getTenantId, tenantId)
                    .and(wrapper -> wrapper.eq(FinCreditLimitRequest::getWorkflowBusinessKey, event.getBusinessKey())
                            .or().eq(FinCreditLimitRequest::getRequestNo, event.getBusinessKey()))
                    .last("FOR UPDATE"));
            if (entity == null) {
                log.info("信控额度审批完成事件未匹配申请单: tenantId={}, businessKey={}",
                        tenantId, event.getBusinessKey());
                markInboxProcessed(tenantId, event.getEventId());
                return;
            }
            if (StringUtils.hasText(entity.getProcessInstanceId())
                    && StringUtils.hasText(event.getProcessInstanceId())
                    && !entity.getProcessInstanceId().equals(event.getProcessInstanceId())) {
                log.warn("信控额度审批完成事件流程实例不匹配，已忽略: requestNo={}, expected={}, actual={}",
                        entity.getRequestNo(), entity.getProcessInstanceId(), event.getProcessInstanceId());
                markInboxProcessed(tenantId, event.getEventId());
                return;
            }
            if (!"APPROVING".equals(entity.getStatus()) && !"DRAFT".equals(entity.getStatus())) {
                markInboxProcessed(tenantId, event.getEventId());
                return;
            }
            String result = event.getResult() == null ? "" : event.getResult().toUpperCase(Locale.ROOT);
            if ("APPROVED".equals(result)) {
                creditControlService.applyApprovedAdjustment(tenantId, entity);
                entity.setStatus("APPROVED");
            } else if ("REJECTED".equals(result)) {
                entity.setStatus("REJECTED");
            } else {
                entity.setStatus("CANCELLED");
            }
            if (!StringUtils.hasText(entity.getProcessInstanceId())
                    && StringUtils.hasText(event.getProcessInstanceId())) {
                entity.setProcessInstanceId(event.getProcessInstanceId());
            }
            entity.setUpdateBy("workflow");
            entity.setUpdateTime(LocalDateTime.now());
            int rows = requestMapper.updateById(entity);
            if (rows != 1) {
                throw new BusinessException(409, "信控额度申请单更新并发冲突");
            }
            markInboxProcessed(tenantId, event.getEventId());
        });
    }

    private boolean isInboxProcessed(Long tenantId, String eventId) {
        FinInboxEvent existing = inboxEventMapper.selectOne(new LambdaQueryWrapper<FinInboxEvent>()
                .eq(FinInboxEvent::getTenantId, tenantId)
                .eq(FinInboxEvent::getConsumerName, INBOX_CONSUMER)
                .eq(FinInboxEvent::getEventId, eventId)
                .last("LIMIT 1"));
        return existing != null && "PROCESSED".equals(existing.getStatus());
    }

    private void reserveInbox(WorkflowStartClient.ProcessCompletedEvent event) {
        FinInboxEvent inbox = new FinInboxEvent();
        inbox.setTenantId(event.getTenantId());
        inbox.setConsumerName(INBOX_CONSUMER);
        inbox.setEventId(event.getEventId());
        inbox.setEventType(StringUtils.hasText(event.getEventType())
                ? event.getEventType() : "workflow.process.completed.v1");
        inbox.setSourceKey(event.getBusinessKey());
        String payload = serializeEvent(event);
        inbox.setPayloadSha256(sha256(payload));
        inbox.setActionSha256(sha256(INBOX_CONSUMER + "|" + event.getTenantId() + "|" + event.getBusinessKey()));
        inbox.setEventPayload(payload);
        inbox.setStatus("RECEIVED");
        inboxEventMapper.reserve(inbox);
    }

    private void markInboxProcessed(Long tenantId, String eventId) {
        if (!StringUtils.hasText(eventId) || inboxEventMapper == null) {
            return;
        }
        inboxEventMapper.update(null, new LambdaUpdateWrapper<FinInboxEvent>()
                .eq(FinInboxEvent::getTenantId, tenantId)
                .eq(FinInboxEvent::getConsumerName, INBOX_CONSUMER)
                .eq(FinInboxEvent::getEventId, eventId)
                .set(FinInboxEvent::getStatus, "PROCESSED")
                .set(FinInboxEvent::getUpdateTime, LocalDateTime.now()));
    }

    private String serializeEvent(WorkflowStartClient.ProcessCompletedEvent event) {
        if (objectMapper == null) {
            return String.valueOf(event);
        }
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            return event.getEventId() + "|" + event.getBusinessKey() + "|" + event.getResult();
        }
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private <T> T inNewTransaction(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> action.get());
    }

    private CreditDtos.LimitRequestView toView(FinCreditLimitRequest entity) {
        return CreditDtos.LimitRequestView.builder()
                .id(entity.getId()).requestNo(entity.getRequestNo()).poolId(entity.getPoolId())
                .adjustType(entity.getAdjustType())
                .deltaAmount(entity.getDeltaAmount() == null ? null : entity.getDeltaAmount().toPlainString())
                .targetAmount(entity.getTargetAmount() == null ? null : entity.getTargetAmount().toPlainString())
                .expireTime(entity.getExpireTime()).reason(entity.getReason()).status(entity.getStatus())
                .processInstanceId(entity.getProcessInstanceId()).version(entity.getVersion()).build();
    }

    /** 申请单草稿准备结果。 */
    private record DraftPreparation(FinCreditLimitRequest entity, FinCreditPool pool, boolean replayed) {
    }
}
