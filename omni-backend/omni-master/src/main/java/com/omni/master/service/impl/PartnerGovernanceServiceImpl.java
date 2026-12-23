package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.client.MasterWorkflowClient;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerBankAccount;
import com.omni.master.entity.MdPartnerChangeLog;
import com.omni.master.entity.MdPartnerChangeRequest;
import com.omni.master.entity.MdPartnerExtCode;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.entity.MdPartnerPolicy;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.entity.MdPartnerTaxProfile;
import com.omni.master.entity.MdSyncInbox;
import com.omni.master.mapper.MdPartnerBankAccountMapper;
import com.omni.master.mapper.MdPartnerChangeLogMapper;
import com.omni.master.mapper.MdPartnerChangeRequestMapper;
import com.omni.master.mapper.MdPartnerExtCodeMapper;
import com.omni.master.mapper.MdPartnerLegalEntityMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.mapper.MdPartnerTaxProfileMapper;
import com.omni.master.mapper.MdSyncInboxMapper;
import com.omni.master.security.MasterPiiMasker;
import com.omni.master.security.MasterSystemScope;
import com.omni.master.service.PartnerGovernanceService;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.PartnerPolicyService;
import com.omni.master.service.PartnerProfileService;
import com.omni.master.service.support.MasterDomainEventPublisher;
import com.omni.master.service.support.PartnerAuthorityGuard;
import com.omni.master.service.support.PartnerFieldDiffCalculator;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 客商治理服务实现。
 * <p>策略解析严格基于数据库现行客商分类/板块，防止调用方通过伪造请求字段绕过审批；
 * Workflow 启动置于数据库事务之外，配合幂等键与状态回写避免孤儿流程；审批完成按
 * {@code producer}、{@code processInstanceId} 与 Inbox 去重校验并原子合入生效主档与子表。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartnerGovernanceServiceImpl implements PartnerGovernanceService {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String BUSINESS_TYPE = "PARTNER_CHANGE_REQUEST";
    private static final String WORKFLOW_PRODUCER = "omni-workflow";

    private final MdPartnerMapper partnerMapper;
    private final MdPartnerRoleMapper partnerRoleMapper;
    private final MdPartnerChangeRequestMapper changeRequestMapper;
    private final MdPartnerChangeLogMapper changeLogMapper;
    private final MdPartnerTaxProfileMapper taxProfileMapper;
    private final MdPartnerBankAccountMapper bankAccountMapper;
    private final MdPartnerLegalEntityMapper partnerLegalEntityMapper;
    private final MdPartnerExtCodeMapper extCodeMapper;
    private final MdSyncInboxMapper inboxMapper;
    private final PartnerPolicyService policyService;
    private final PartnerLegalEntityService partnerLegalEntityService;
    private final PartnerProfileService partnerProfileService;
    private final MasterWorkflowClient workflowClient;
    private final MasterDomainEventPublisher domainEventPublisher;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerChangeSubmitVO submitChange(Long partnerId,
                                                          MasterRequests.PartnerChangeSubmitRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Long tenantId = actor.tenantId();
        if (StringUtils.hasText(request.getClientRequestId())) {
            MdPartnerChangeRequest replayed = changeRequestMapper.selectOne(
                    new LambdaQueryWrapper<MdPartnerChangeRequest>()
                            .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                            .eq(MdPartnerChangeRequest::getClientRequestId, request.getClientRequestId().trim())
                            .last("LIMIT 1"));
            if (replayed != null) {
                return MasterViews.PartnerChangeSubmitVO.builder()
                        .action("APPROVAL_SUBMITTED")
                        .changedFields(List.of())
                        .changeRequest(toVO(replayed))
                        .build();
            }
        }
        MdPartner partner = requirePartner(tenantId, partnerId);
        String roleCode = StringUtils.hasText(request.getRoleCode()) ? request.getRoleCode() : "ALL";
        Map<String, Object> before = snapshot(partner, request.getLegalEntityCode(),
                "SUPPLIER".equals(roleCode) ? "SUPPLIER" : "CUSTOMER");
        Map<String, Object> after = new LinkedHashMap<>(before);
        applyRequestToMap(after, request);
        List<PartnerFieldDiffCalculator.FieldDiff> diffs =
                PartnerFieldDiffCalculator.diff(before, changesOnly(request));
        Set<String> changedFields = PartnerFieldDiffCalculator.changedFields(diffs);
        boolean onboarding = "ONBOARDING".equals(request.getChangeType());
        if (changedFields.isEmpty() && !onboarding) {
            throw new BusinessException(409, "没有可提交的变更字段");
        }
        // 字段级权限：后端服务层显式校权，不依赖前端置灰
        if (changedFields.contains("partnerName")) {
            PartnerAuthorityGuard.require("master:partner:rename", "缺少客商更名权限");
        }
        if (changedFields.contains("creditCode") || changedFields.contains("taxNo")
                || changedFields.contains("bankAccountNo")) {
            PartnerAuthorityGuard.require("master:partner:tax-change", "缺少客商税号/开票信息变更权限");
        }
        // 严格以客商当前已持久化板块/分类解析策略，防止通过请求体篡改分类绕过审批
        String segment = StringUtils.hasText(partner.getBusinessSegment()) ? partner.getBusinessSegment() : "DEFAULT";
        String category = StringUtils.hasText(partner.getPartnerCategory()) ? partner.getPartnerCategory() : "DIRECT";
        MdPartnerPolicy policy = policyService.resolve(tenantId, segment, roleCode, category);
        if (policy == null) {
            throw new BusinessException(409, "未配置客商治理策略");
        }
        if (policy.getExemptInternalPartner() != null && policy.getExemptInternalPartner() == 1
                && Integer.valueOf(1).equals(partner.getIsInternal())
                && onboarding) {
            inNewTransaction(() -> {
                applyDirect(tenantId, partner, after, diffs, request, actor, true);
                return null;
            });
            return MasterViews.PartnerChangeSubmitVO.builder()
                    .action("APPLIED_DIRECT").changedFields(new ArrayList<>(changedFields)).build();
        }
        validateRequiredBeforeSubmit(tenantId, partnerId, policy);
        boolean trigger = onboarding || intersects(policy, changedFields);
        if ("EXEMPT".equals(policy.getApprovalMode()) || !trigger) {
            inNewTransaction(() -> {
                applyDirect(tenantId, partner, after, diffs, request, actor, onboarding);
                return null;
            });
            return MasterViews.PartnerChangeSubmitVO.builder()
                    .action("APPLIED_DIRECT").changedFields(new ArrayList<>(changedFields)).build();
        }
        return submitForApproval(tenantId, partner, request, before, after, diffs, policy, actor);
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerChangeRequestVO> listRequests(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return changeRequestMapper.selectList(new LambdaQueryWrapper<MdPartnerChangeRequest>()
                        .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                        .eq(partnerId != null, MdPartnerChangeRequest::getPartnerId, partnerId)
                        .orderByDesc(MdPartnerChangeRequest::getId))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerChangeRequestVO getRequest(Long id) {
        return toVO(requireChangeRequest(ServiceIdentityContext.requireTenantId(), id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerChangeRequestVO financeSupplement(Long id,
                                                                 MasterRequests.PartnerFinanceSupplementRequest request) {
        PartnerAuthorityGuard.require("master:partner:finance-approve", "缺少财务审补录权限");
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerChangeRequest changeRequest = requireChangeRequest(tenantId, id);
        if (!"APPROVING".equals(changeRequest.getStatus())) {
            throw new BusinessException(409, "仅审批中的变更单可以补录财务信息");
        }
        if (request.getVersion() != null && !request.getVersion().equals(changeRequest.getVersion())) {
            throw new BusinessException(409, "变更单已被修改，请刷新后重试");
        }
        Map<String, Object> supplement = new LinkedHashMap<>(readMap(changeRequest.getFinanceSupplementJson()));
        if (StringUtils.hasText(request.getLegalEntityCode())) {
            supplement.put("legalEntityCode", request.getLegalEntityCode().trim());
        }
        if (StringUtils.hasText(request.getRoleCode())) {
            supplement.put("roleCode", request.getRoleCode().trim());
        }
        if (StringUtils.hasText(request.getFinanceAccountCode())) {
            supplement.put("financeAccountCode", request.getFinanceAccountCode().trim());
        }
        if (StringUtils.hasText(request.getPaymentTermCode())) {
            supplement.put("paymentTermCode", request.getPaymentTermCode().trim());
        }
        if (StringUtils.hasText(request.getPartnerCategory())) {
            supplement.put("partnerCategory", request.getPartnerCategory().trim());
        }
        int updated = changeRequestMapper.update(null, new LambdaUpdateWrapper<MdPartnerChangeRequest>()
                .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                .eq(MdPartnerChangeRequest::getId, id)
                .eq(MdPartnerChangeRequest::getVersion, changeRequest.getVersion())
                .set(MdPartnerChangeRequest::getFinanceSupplementJson, writeJson(supplement))
                .set(MdPartnerChangeRequest::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "变更单已被修改，请刷新后重试");
        }
        return toVO(requireChangeRequest(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerChangeRequestVO cancel(Long id, String reason) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Long tenantId = actor.tenantId();
        MdPartnerChangeRequest changeRequest = requireChangeRequest(tenantId, id);
        if (!"DRAFT".equals(changeRequest.getStatus())
                && !"SUBMITTED".equals(changeRequest.getStatus())
                && !"APPROVING".equals(changeRequest.getStatus())) {
            throw new BusinessException(409, "当前状态不允许撤回变更单: " + changeRequest.getStatus());
        }
        String cancelReason = StringUtils.hasText(reason) ? reason.trim() : "申请人主动撤回";
        int updated = changeRequestMapper.update(null, new LambdaUpdateWrapper<MdPartnerChangeRequest>()
                .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                .eq(MdPartnerChangeRequest::getId, id)
                .eq(MdPartnerChangeRequest::getVersion, changeRequest.getVersion())
                .set(MdPartnerChangeRequest::getStatus, "CANCELLED")
                .set(MdPartnerChangeRequest::getRejectReason, cancelReason)
                .set(MdPartnerChangeRequest::getCompletedTime, LocalDateTime.now())
                .set(MdPartnerChangeRequest::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "变更单已被修改，请刷新后重试");
        }
        insertChangeLog(tenantId, changeRequest.getPartnerId(), id, changeRequest.getProcessInstanceId(),
                "CANCEL_CMD", "changeRequestStatus", changeRequest.getStatus(), "CANCELLED", actor, cancelReason);
        return toVO(requireChangeRequest(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerChangeLogVO> listChangeLogs(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        boolean revealPii = MasterPiiMasker.canViewPii();
        return changeLogMapper.selectList(new LambdaQueryWrapper<MdPartnerChangeLog>()
                        .eq(MdPartnerChangeLog::getTenantId, tenantId)
                        .eq(MdPartnerChangeLog::getPartnerId, partnerId)
                        .orderByDesc(MdPartnerChangeLog::getId)
                        .last("LIMIT 200"))
                .stream()
                .map(item -> MasterViews.PartnerChangeLogVO.builder()
                        .id(item.getId())
                        .fieldName(item.getFieldName())
                        .oldValue(revealPii ? item.getOldValue() : maskField(item.getFieldName(), item.getOldValue()))
                        .newValue(revealPii ? item.getNewValue() : maskField(item.getFieldName(), item.getNewValue()))
                        .operatedTime(item.getOperatedTime() == null ? null : item.getOperatedTime().format(TIME_FORMATTER))
                        .operatorName(item.getOperatorName())
                        .build())
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void completeWorkflow(MasterWorkflowClient.ProcessCompletedEvent event) {
        if (event == null || !"workflow.process.completed.v1".equals(event.getEventType())
                || !BUSINESS_TYPE.equals(event.getBusinessType())
                || (StringUtils.hasText(event.getProducer()) && !WORKFLOW_PRODUCER.equals(event.getProducer()))
                || event.getTenantId() == null || event.getTenantId() <= 0
                || !StringUtils.hasText(event.getBusinessKey())) {
            return;
        }
        Long tenantId = event.getTenantId();
        MasterSystemScope.runAsSystem(tenantId, () -> {
            MdSyncInbox inbox = new MdSyncInbox();
            inbox.setTenantId(tenantId);
            inbox.setEventId(StringUtils.hasText(event.getEventId())
                    ? event.getEventId() : event.getProcessInstanceId() + ":" + event.getResult());
            inbox.setSourceDomain("WORKFLOW");
            inbox.setSourceType("PARTNER_CHANGE_REQUEST");
            inbox.setSourceId(event.getBusinessKey());
            inbox.setStatus("PROCESSED");
            inbox.setCreateTime(LocalDateTime.now());
            try {
                inboxMapper.insert(inbox);
            } catch (DuplicateKeyException duplicate) {
                log.info("客商变更审批回执已消费，幂等跳过: tenantId={}, eventId={}", tenantId, inbox.getEventId());
                return;
            }
            MdPartnerChangeRequest changeRequest = changeRequestMapper.selectOne(
                    new LambdaQueryWrapper<MdPartnerChangeRequest>()
                            .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                            .eq(MdPartnerChangeRequest::getRequestNo, event.getBusinessKey())
                            .last("FOR UPDATE"));
            if (changeRequest == null) {
                throw new IllegalStateException("客商变更单不存在，等待重试: " + event.getBusinessKey());
            }
            if ("APPROVED".equals(changeRequest.getStatus())
                    || "REJECTED".equals(changeRequest.getStatus())
                    || "CANCELLED".equals(changeRequest.getStatus())) {
                return;
            }
            if (StringUtils.hasText(changeRequest.getProcessInstanceId())
                    && StringUtils.hasText(event.getProcessInstanceId())
                    && !changeRequest.getProcessInstanceId().equals(event.getProcessInstanceId())) {
                log.warn("客商变更单流程实例不匹配，已忽略: requestNo={}, expected={}, actual={}",
                        changeRequest.getRequestNo(), changeRequest.getProcessInstanceId(),
                        event.getProcessInstanceId());
                return;
            }
            String result = event.getResult() == null ? "" : event.getResult().toUpperCase(Locale.ROOT);
            if ("CANCELLED".equals(result) || "WITHDRAWN".equals(result)) {
                finishRequest(tenantId, changeRequest.getId(), "CANCELLED", "审批流程已取消");
                return;
            }
            if (!"APPROVED".equals(result)) {
                finishRequest(tenantId, changeRequest.getId(), "REJECTED", "审批驳回");
                if ("ONBOARDING".equals(changeRequest.getChangeType())) {
                    partnerMapper.update(null, new LambdaUpdateWrapper<MdPartner>()
                            .eq(MdPartner::getTenantId, tenantId)
                            .eq(MdPartner::getId, changeRequest.getPartnerId())
                            .set(MdPartner::getApprovalStatus, "REJECTED")
                            .set(MdPartner::getUpdateTime, LocalDateTime.now())
                            .setSql("version = version + 1"));
                }
                return;
            }
            MdPartner partner = requirePartner(tenantId, changeRequest.getPartnerId());
            Map<String, Object> after = readMap(changeRequest.getAfterSnapshotJson());
            applyPartnerFields(tenantId, partner, after, true);
            MdPartner refreshedPartner = requirePartner(tenantId, changeRequest.getPartnerId());
            Map<String, Object> supplement = new LinkedHashMap<>();
            if (StringUtils.hasText(changeRequest.getLegalEntityCode())) {
                supplement.put("legalEntityCode", changeRequest.getLegalEntityCode());
            }
            if (after.get("legalEntityCode") != null) {
                supplement.put("legalEntityCode", after.get("legalEntityCode"));
            }
            if (after.get("roleCode") != null) {
                supplement.put("roleCode", after.get("roleCode"));
            }
            if (after.get("financeAccountCode") != null) {
                supplement.put("financeAccountCode", after.get("financeAccountCode"));
            }
            if (after.get("paymentTermCode") != null) {
                supplement.put("paymentTermCode", after.get("paymentTermCode"));
            }
            supplement.putAll(readMap(changeRequest.getFinanceSupplementJson()));
            applyFinanceSupplement(tenantId, refreshedPartner, supplement, changeRequest, event.getProcessInstanceId());
            if (after.get("taxNo") != null) {
                upsertTaxNo(tenantId, refreshedPartner, String.valueOf(after.get("taxNo")));
            }
            if (after.get("bankAccountNo") != null) {
                upsertBankAccountNo(tenantId, refreshedPartner, String.valueOf(after.get("bankAccountNo")));
            }
            if (after.get("extSystem") != null && after.get("extCode") != null) {
                upsertExtCode(tenantId, refreshedPartner.getId(), String.valueOf(after.get("extSystem")),
                        String.valueOf(after.get("extCode")));
            }
            List<Map<String, Object>> diffEntries = readList(changeRequest.getDiffJson());
            writeChangeLogs(tenantId, changeRequest, refreshedPartner.getId(), diffEntries,
                    event.getProcessInstanceId(), "WORKFLOW_APPROVAL");
            finishRequest(tenantId, changeRequest.getId(), "APPROVED", null);
            MdPartner latest = requirePartner(tenantId, changeRequest.getPartnerId());
            domainEventPublisher.publishPartnerApproved(latest, changeRequest.getRequestNo(),
                    event.getProcessInstanceId());
            domainEventPublisher.publishPartnerUpdated(latest, activeRoles(tenantId, latest.getId()));
            log.info("客商变更审批通过并已合入生效主档: tenantId={}, partnerId={}, changeRequestNo={}",
                    tenantId, latest.getId(), changeRequest.getRequestNo());
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerVO blacklist(Long partnerId, MasterRequests.PartnerBlacklistRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Long tenantId = actor.tenantId();
        MdPartner partner = requirePartner(tenantId, partnerId);
        if (Integer.valueOf(1).equals(partner.getIsInternal())) {
            throw new BusinessException(409, "内部客商不允许拉黑");
        }
        if (!partner.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "伙伴已被修改，请刷新后重试");
        }
        if (Integer.valueOf(1).equals(partner.getBlacklisted())) {
            throw new BusinessException(409, "伙伴已在黑名单中");
        }
        int updated = partnerMapper.update(null, new LambdaUpdateWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partnerId)
                .eq(MdPartner::getVersion, request.getVersion())
                .set(MdPartner::getBlacklisted, 1)
                .set(MdPartner::getBlacklistReason, request.getReason().trim())
                .set(MdPartner::getBlacklistedTime, LocalDateTime.now())
                .set(MdPartner::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "伙伴已被修改，请刷新后重试");
        }
        insertChangeLog(tenantId, partnerId, null, null, "BLACKLIST_CMD", "blacklisted",
                "0", "1", actor, request.getReason());
        MdPartner latest = requirePartner(tenantId, partnerId);
        domainEventPublisher.publishPartnerUpdated(latest, activeRoles(tenantId, partnerId));
        return toPartnerVO(latest);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerVO restoreBlacklist(Long partnerId, MasterRequests.VersionRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Long tenantId = actor.tenantId();
        MdPartner partner = requirePartner(tenantId, partnerId);
        if (request.getVersion() == null || !partner.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "伙伴已被修改，请刷新后重试");
        }
        if (!Integer.valueOf(1).equals(partner.getBlacklisted())) {
            throw new BusinessException(409, "伙伴当前不在黑名单中");
        }
        int updated = partnerMapper.update(null, new LambdaUpdateWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partnerId)
                .eq(MdPartner::getVersion, request.getVersion())
                .set(MdPartner::getBlacklisted, 0)
                .set(MdPartner::getBlacklistReason, null)
                .set(MdPartner::getBlacklistedTime, null)
                .set(MdPartner::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "伙伴已被修改，请刷新后重试");
        }
        insertChangeLog(tenantId, partnerId, null, null, "BLACKLIST_CMD", "blacklisted",
                "1", "0", actor, "解禁");
        MdPartner latest = requirePartner(tenantId, partnerId);
        domainEventPublisher.publishPartnerUpdated(latest, activeRoles(tenantId, partnerId));
        return toPartnerVO(latest);
    }

    private MasterViews.PartnerChangeSubmitVO submitForApproval(
            Long tenantId, MdPartner partner, MasterRequests.PartnerChangeSubmitRequest request,
            Map<String, Object> before, Map<String, Object> after,
            List<PartnerFieldDiffCalculator.FieldDiff> diffs, MdPartnerPolicy policy,
            ServiceRequestIdentity actor) {
        String category = "ONBOARDING".equals(request.getChangeType())
                && StringUtils.hasText(policy.getWorkflowCategory())
                ? policy.getWorkflowCategory() : "partner_change";
        MasterWorkflowClient.PublishedModel model = publishedModel(tenantId, category);
        if (StringUtils.hasText(request.getLegalEntityCode())) {
            after.put("legalEntityCode", request.getLegalEntityCode().trim());
        }
        if (StringUtils.hasText(request.getRoleCode())) {
            after.put("roleCode", request.getRoleCode().trim());
        }
        // TX1：校验并发在途单据并落盘 SUBMITTED/PENDING 变更单
        MdPartnerChangeRequest changeRequest = inNewTransaction(() -> {
            Long activeCount = changeRequestMapper.selectCount(new LambdaQueryWrapper<MdPartnerChangeRequest>()
                    .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                    .eq(MdPartnerChangeRequest::getPartnerId, partner.getId())
                    .in(MdPartnerChangeRequest::getStatus, "SUBMITTED", "APPROVING"));
            if (activeCount != null && activeCount > 0) {
                throw new BusinessException(409, "该客商已有在途变更审批单，请先完成或撤回后再提交");
            }
            ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
            String requestNo = "PCR-" + tenantId + "-"
                    + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            MdPartnerChangeRequest draft = new MdPartnerChangeRequest();
            draft.setTenantId(tenantId);
            draft.setPartnerId(partner.getId());
            draft.setRequestNo(requestNo);
            draft.setClientRequestId(StringUtils.hasText(request.getClientRequestId())
                    ? request.getClientRequestId().trim() : null);
            draft.setChangeType(request.getChangeType());
            draft.setStatus("SUBMITTED");
            draft.setBeforeSnapshotJson(writeJson(before));
            draft.setAfterSnapshotJson(writeJson(after));
            draft.setDiffJson(writeJson(diffs));
            draft.setApprovalAttempt(1);
            draft.setWorkflowRequestId("PCR-WF-" + tenantId + "-" + requestNo);
            draft.setWorkflowBusinessKey(requestNo);
            draft.setWorkflowModelVersionId(model.getId());
            draft.setWorkflowStartStatus("PENDING");
            draft.setSubmittedUserId(actor.userId());
            draft.setSubmittedUnitId(scope == null ? null : scope.primaryUnitId());
            draft.setLegalEntityCode(StringUtils.hasText(request.getLegalEntityCode())
                    ? request.getLegalEntityCode().trim() : null);
            draft.setSubmittedBy(actor.username());
            draft.setSubmittedTime(LocalDateTime.now());
            draft.setVersion(0);
            draft.setDeleted(0);
            changeRequestMapper.insert(draft);
            return draft;
        });

        // 事务外调用 Workflow 启动审批，避免 DB 长事务及未提交不可见
        MasterWorkflowClient.StartRequest start = new MasterWorkflowClient.StartRequest();
        start.setRequestId(changeRequest.getWorkflowRequestId());
        start.setTenantId(tenantId);
        start.setModelVersionId(model.getId());
        start.setBusinessType(BUSINESS_TYPE);
        start.setBusinessKey(changeRequest.getRequestNo());
        start.setStartUserId(actor.userId());
        start.setStartUserName(actor.username());
        start.setTitle("客商变更审批 " + changeRequest.getRequestNo() + " · " + partner.getPartnerName());
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("partnerApprovalMode", policy.getApprovalMode());
        variables.put("changeType", request.getChangeType());
        variables.put("partnerId", partner.getId());
        variables.put("changeRequestId", changeRequest.getId());
        variables.put("changeRequestNo", changeRequest.getRequestNo());
        start.setVariables(variables);

        MasterWorkflowClient.StartResponse startData;
        try {
            var startResponse = workflowClient.start(tenantId, start);
            if (startResponse == null || startResponse.getCode() != 200 || startResponse.getData() == null
                    || !StringUtils.hasText(startResponse.getData().getProcessInstanceId())) {
                markWorkflowStartFailed(tenantId, changeRequest.getId(), "Workflow 返回空实例 ID");
                throw new BusinessException(503, "客商变更审批流程启动失败");
            }
            startData = startResponse.getData();
        } catch (FeignException exception) {
            markWorkflowStartFailed(tenantId, changeRequest.getId(), exception.getMessage());
            throw new BusinessException(503, "Workflow 客商变更审批服务暂时不可用");
        }

        // TX2：更新变更单为 APPROVING 并回写流程实例 ID
        MdPartnerChangeRequest saved = inNewTransaction(() -> {
            changeRequestMapper.update(null, new LambdaUpdateWrapper<MdPartnerChangeRequest>()
                    .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                    .eq(MdPartnerChangeRequest::getId, changeRequest.getId())
                    .eq(MdPartnerChangeRequest::getStatus, "SUBMITTED")
                    .set(MdPartnerChangeRequest::getStatus, "APPROVING")
                    .set(MdPartnerChangeRequest::getWorkflowRequestId, startData.getRequestId())
                    .set(MdPartnerChangeRequest::getProcessInstanceId, startData.getProcessInstanceId())
                    .set(MdPartnerChangeRequest::getWorkflowStartStatus, "STARTED")
                    .set(MdPartnerChangeRequest::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            return requireChangeRequest(tenantId, changeRequest.getId());
        });

        return MasterViews.PartnerChangeSubmitVO.builder()
                .action("APPROVAL_SUBMITTED")
                .changedFields(new ArrayList<>(PartnerFieldDiffCalculator.changedFields(diffs)))
                .changeRequest(toVO(saved))
                .build();
    }

    private void markWorkflowStartFailed(Long tenantId, Long changeRequestId, String errorMessage) {
        try {
            inNewTransaction(() -> {
                String truncated = errorMessage == null ? "启动失败"
                        : (errorMessage.length() > 480 ? errorMessage.substring(0, 480) : errorMessage);
                changeRequestMapper.update(null, new LambdaUpdateWrapper<MdPartnerChangeRequest>()
                        .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                        .eq(MdPartnerChangeRequest::getId, changeRequestId)
                        .eq(MdPartnerChangeRequest::getStatus, "SUBMITTED")
                        .set(MdPartnerChangeRequest::getStatus, "DRAFT")
                        .set(MdPartnerChangeRequest::getWorkflowStartStatus, "FAILED")
                        .set(MdPartnerChangeRequest::getWorkflowStartError, truncated)
                        .set(MdPartnerChangeRequest::getUpdateTime, LocalDateTime.now())
                        .setSql("version = version + 1"));
                return null;
            });
        } catch (RuntimeException ignored) {
            // 补偿失败时不覆盖原 503 异常
        }
    }

    private MasterWorkflowClient.PublishedModel publishedModel(Long tenantId, String category) {
        try {
            var response = workflowClient.currentModel(tenantId, category);
            if (response == null || response.getCode() != 200 || response.getData() == null
                    || response.getData().getId() == null) {
                throw new BusinessException(409, "未发布客商审批流程模型: " + category);
            }
            return response.getData();
        } catch (FeignException exception) {
            throw new BusinessException(503, "Workflow 流程模型服务暂时不可用");
        }
    }

    private void applyDirect(Long tenantId, MdPartner partner, Map<String, Object> after,
                             List<PartnerFieldDiffCalculator.FieldDiff> diffs,
                             MasterRequests.PartnerChangeSubmitRequest request,
                             ServiceRequestIdentity actor, boolean markApproved) {
        applyPartnerFields(tenantId, partner, after, markApproved);
        MdPartner refreshedPartner = requirePartner(tenantId, partner.getId());
        if (after.get("taxNo") != null) {
            upsertTaxNo(tenantId, refreshedPartner, String.valueOf(after.get("taxNo")));
        }
        if (after.get("bankAccountNo") != null) {
            upsertBankAccountNo(tenantId, refreshedPartner, String.valueOf(after.get("bankAccountNo")));
        }
        Map<String, Object> supplement = new LinkedHashMap<>();
        if (StringUtils.hasText(request.getLegalEntityCode())) {
            supplement.put("legalEntityCode", request.getLegalEntityCode());
        }
        if (StringUtils.hasText(request.getRoleCode())) {
            supplement.put("roleCode", request.getRoleCode());
        }
        if (after.get("financeAccountCode") != null) {
            supplement.put("financeAccountCode", after.get("financeAccountCode"));
        }
        if (after.get("paymentTermCode") != null) {
            supplement.put("paymentTermCode", after.get("paymentTermCode"));
        }
        applyFinanceSupplement(tenantId, refreshedPartner, supplement, null, null);
        if (after.get("extSystem") != null && after.get("extCode") != null) {
            upsertExtCode(tenantId, refreshedPartner.getId(), String.valueOf(after.get("extSystem")),
                    String.valueOf(after.get("extCode")));
        }
        for (PartnerFieldDiffCalculator.FieldDiff diff : diffs) {
            insertChangeLog(tenantId, partner.getId(), null, null, "DIRECT", diff.field(),
                    diff.oldValue(), diff.newValue(), actor, request.getReason());
        }
        MdPartner latest = requirePartner(tenantId, partner.getId());
        domainEventPublisher.publishPartnerUpdated(latest, activeRoles(tenantId, partner.getId()));
        log.info("客商非敏感变更直接生效: tenantId={}, partnerId={}, fields={}",
                tenantId, partner.getId(), diffs.size());
    }

    private void applyPartnerFields(Long tenantId, MdPartner partner, Map<String, Object> after, boolean markApproved) {
        LambdaUpdateWrapper<MdPartner> update = new LambdaUpdateWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(MdPartner::getId, partner.getId())
                .eq(partner.getVersion() != null, MdPartner::getVersion, partner.getVersion());
        boolean changed = false;
        if (after.get("partnerName") != null
                && !Objects.equals(String.valueOf(after.get("partnerName")), partner.getPartnerName())) {
            String name = String.valueOf(after.get("partnerName")).trim();
            update.set(MdPartner::getPartnerName, name).set(MdPartner::getNormalizedName, normalize(name));
            changed = true;
        }
        if (after.get("shortName") != null
                && !Objects.equals(String.valueOf(after.get("shortName")), partner.getShortName())) {
            update.set(MdPartner::getShortName, String.valueOf(after.get("shortName")).trim());
            changed = true;
        }
        if (after.get("creditCode") != null) {
            String normalizedCredit = String.valueOf(after.get("creditCode"))
                    .replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
            if (!Objects.equals(normalizedCredit, partner.getCreditCode())) {
                update.set(MdPartner::getCreditCode, normalizedCredit);
                changed = true;
            }
        }
        if (after.get("partnerCategory") != null
                && !Objects.equals(String.valueOf(after.get("partnerCategory")), partner.getPartnerCategory())) {
            update.set(MdPartner::getPartnerCategory, String.valueOf(after.get("partnerCategory")));
            changed = true;
        }
        if (after.get("businessSegment") != null
                && !Objects.equals(String.valueOf(after.get("businessSegment")), partner.getBusinessSegment())) {
            update.set(MdPartner::getBusinessSegment, String.valueOf(after.get("businessSegment")));
            changed = true;
        }
        if (markApproved && !"APPROVED".equals(partner.getApprovalStatus())) {
            update.set(MdPartner::getApprovalStatus, "APPROVED");
            changed = true;
        }
        if (!changed) {
            return;
        }
        update.set(MdPartner::getUpdateTime, LocalDateTime.now()).setSql("version = version + 1");
        try {
            int rows = partnerMapper.update(null, update);
            if (rows != 1) {
                throw new BusinessException(409, "客商主档并发冲突，请刷新后重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "客商统一社会信用代码或编码已存在");
        }
    }

    private void applyFinanceSupplement(Long tenantId, MdPartner partner, Map<String, Object> supplement,
                                        MdPartnerChangeRequest changeRequest, String processInstanceId) {
        if (supplement == null || supplement.isEmpty()) {
            return;
        }
        String legalEntityCode = supplement.get("legalEntityCode") == null
                ? null : String.valueOf(supplement.get("legalEntityCode"));
        String roleCode = supplement.get("roleCode") == null
                ? "CUSTOMER" : String.valueOf(supplement.get("roleCode"));
        if (StringUtils.hasText(legalEntityCode)
                && (supplement.get("financeAccountCode") != null || supplement.get("paymentTermCode") != null)) {
            MasterViews.PartnerLegalEntityVO binding = partnerLegalEntityService.findBinding(
                    tenantId, partner.getId(), legalEntityCode, roleCode);
            if (binding != null) {
                LambdaUpdateWrapper<MdPartnerLegalEntity> update = new LambdaUpdateWrapper<MdPartnerLegalEntity>()
                        .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                        .eq(MdPartnerLegalEntity::getId, binding.getId());
                if (supplement.get("financeAccountCode") != null) {
                    String newVal = String.valueOf(supplement.get("financeAccountCode"));
                    update.set(MdPartnerLegalEntity::getFinanceAccountCode, newVal);
                    if (changeRequest != null) {
                        insertChangeLog(tenantId, partner.getId(), changeRequest.getId(), processInstanceId,
                                "WORKFLOW_APPROVAL", "financeAccountCode", binding.getFinanceAccountCode(),
                                newVal, null, "财务审补录");
                    }
                }
                if (supplement.get("paymentTermCode") != null) {
                    String newVal = String.valueOf(supplement.get("paymentTermCode"));
                    update.set(MdPartnerLegalEntity::getPaymentTermCode, newVal);
                    if (changeRequest != null) {
                        insertChangeLog(tenantId, partner.getId(), changeRequest.getId(), processInstanceId,
                                "WORKFLOW_APPROVAL", "paymentTermCode", binding.getPaymentTermCode(),
                                newVal, null, "财务审补录");
                    }
                }
                update.set(MdPartnerLegalEntity::getUpdateTime, LocalDateTime.now())
                        .setSql("version = version + 1");
                partnerLegalEntityMapper.update(null, update);
            } else {
                log.warn("财务补录未命中客商法人绑定: tenantId={}, partnerId={}, legalEntityCode={}, roleCode={}",
                        tenantId, partner.getId(), legalEntityCode, roleCode);
            }
        }
        if (supplement.get("partnerCategory") != null
                && !Objects.equals(String.valueOf(supplement.get("partnerCategory")), partner.getPartnerCategory())) {
            String newCat = String.valueOf(supplement.get("partnerCategory"));
            partnerMapper.update(null, new LambdaUpdateWrapper<MdPartner>()
                    .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partner.getId())
                    .set(MdPartner::getPartnerCategory, newCat)
                    .set(MdPartner::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (changeRequest != null) {
                insertChangeLog(tenantId, partner.getId(), changeRequest.getId(), processInstanceId,
                        "WORKFLOW_APPROVAL", "partnerCategory", partner.getPartnerCategory(),
                        newCat, null, "财务审补录");
            }
        }
    }

    private void upsertTaxNo(Long tenantId, MdPartner partner, String taxNo) {
        MdPartnerTaxProfile current = taxProfileMapper.selectOne(new LambdaQueryWrapper<MdPartnerTaxProfile>()
                .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                .eq(MdPartnerTaxProfile::getPartnerId, partner.getId())
                .eq(MdPartnerTaxProfile::getDefaultFlag, 1)
                .eq(MdPartnerTaxProfile::getStatus, 1)
                .orderByDesc(MdPartnerTaxProfile::getId)
                .last("LIMIT 1"));
        if (current != null) {
            taxProfileMapper.update(null, new LambdaUpdateWrapper<MdPartnerTaxProfile>()
                    .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                    .eq(MdPartnerTaxProfile::getId, current.getId())
                    .set(MdPartnerTaxProfile::getTaxNo, taxNo)
                    .set(MdPartnerTaxProfile::getInvoiceTitle, partner.getPartnerName())
                    .set(MdPartnerTaxProfile::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            return;
        }
        MdPartnerTaxProfile profile = new MdPartnerTaxProfile();
        profile.setTenantId(tenantId);
        profile.setPartnerId(partner.getId());
        profile.setTaxNo(taxNo);
        profile.setInvoiceTitle(partner.getPartnerName());
        profile.setTaxpayerType("GENERAL");
        profile.setDefaultFlag(1);
        profile.setStatus(1);
        profile.setVersion(0);
        profile.setDeleted(0);
        taxProfileMapper.insert(profile);
    }

    private void upsertBankAccountNo(Long tenantId, MdPartner partner, String bankAccountNo) {
        if (bankAccountMapper == null) {
            return;
        }
        MdPartnerBankAccount current = bankAccountMapper.selectOne(new LambdaQueryWrapper<MdPartnerBankAccount>()
                .eq(MdPartnerBankAccount::getTenantId, tenantId)
                .eq(MdPartnerBankAccount::getPartnerId, partner.getId())
                .eq(MdPartnerBankAccount::getPrimaryFlag, 1)
                .eq(MdPartnerBankAccount::getStatus, 1)
                .orderByDesc(MdPartnerBankAccount::getId)
                .last("LIMIT 1"));
        if (current != null) {
            bankAccountMapper.update(null, new LambdaUpdateWrapper<MdPartnerBankAccount>()
                    .eq(MdPartnerBankAccount::getTenantId, tenantId)
                    .eq(MdPartnerBankAccount::getId, current.getId())
                    .set(MdPartnerBankAccount::getAccountNo, bankAccountNo)
                    .set(MdPartnerBankAccount::getAccountName, partner.getPartnerName())
                    .set(MdPartnerBankAccount::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            return;
        }
        MdPartnerBankAccount account = new MdPartnerBankAccount();
        account.setTenantId(tenantId);
        account.setPartnerId(partner.getId());
        account.setAccountUsage("BOTH");
        account.setCurrencyCode("CNY");
        account.setAccountName(partner.getPartnerName());
        account.setAccountNo(bankAccountNo);
        account.setBankName("待维护开户行");
        account.setPrimaryFlag(1);
        account.setStatus(1);
        account.setVersion(0);
        account.setDeleted(0);
        bankAccountMapper.insert(account);
    }

    private void upsertExtCode(Long tenantId, Long partnerId, String extSystem, String extCode) {
        MdPartnerExtCode existing = extCodeMapper.selectOne(new LambdaQueryWrapper<MdPartnerExtCode>()
                .eq(MdPartnerExtCode::getTenantId, tenantId)
                .eq(MdPartnerExtCode::getPartnerId, partnerId)
                .eq(MdPartnerExtCode::getExtSystem, extSystem)
                .eq(MdPartnerExtCode::getLegalEntityId, 0L)
                .last("LIMIT 1"));
        try {
            if (existing != null) {
                extCodeMapper.update(null, new LambdaUpdateWrapper<MdPartnerExtCode>()
                        .eq(MdPartnerExtCode::getTenantId, tenantId)
                        .eq(MdPartnerExtCode::getId, existing.getId())
                        .set(MdPartnerExtCode::getExtCode, extCode)
                        .set(MdPartnerExtCode::getUpdateTime, LocalDateTime.now())
                        .setSql("version = version + 1"));
                return;
            }
            MdPartnerExtCode entity = new MdPartnerExtCode();
            entity.setTenantId(tenantId);
            entity.setPartnerId(partnerId);
            entity.setLegalEntityId(0L);
            entity.setExtSystem(extSystem);
            entity.setExtCode(extCode);
            entity.setStatus(1);
            entity.setVersion(0);
            entity.setDeleted(0);
            extCodeMapper.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "外部系统编码已存在: " + extSystem + ":" + extCode);
        }
    }

    private void writeChangeLogs(Long tenantId, MdPartnerChangeRequest changeRequest, Long partnerId,
                                 List<Map<String, Object>> diffEntries, String processInstanceId, String source) {
        ServiceRequestIdentity actor = null;
        try {
            actor = ServiceIdentityContext.require();
        } catch (BusinessException ignored) {
            // 流程回调不携带操作人身份，记录为工作流
        }
        for (Map<String, Object> entry : diffEntries) {
            String field = entry.get("field") == null ? null : String.valueOf(entry.get("field"));
            if (!StringUtils.hasText(field)) {
                continue;
            }
            insertChangeLog(tenantId, partnerId, changeRequest.getId(), processInstanceId, source, field,
                    entry.get("oldValue") == null ? null : String.valueOf(entry.get("oldValue")),
                    entry.get("newValue") == null ? null : String.valueOf(entry.get("newValue")),
                    actor, null);
        }
    }

    private void insertChangeLog(Long tenantId, Long partnerId, Long changeRequestId, String processInstanceId,
                                 String source, String fieldName, String oldValue, String newValue,
                                 ServiceRequestIdentity actor, String reason) {
        MdPartnerChangeLog changeLog = new MdPartnerChangeLog();
        changeLog.setTenantId(tenantId);
        changeLog.setPartnerId(partnerId);
        changeLog.setChangeRequestId(changeRequestId);
        changeLog.setProcessInstanceId(processInstanceId);
        changeLog.setChangeSource(source);
        changeLog.setFieldName(fieldName);
        changeLog.setOldValue(oldValue);
        changeLog.setNewValue(newValue);
        if (actor != null && actor.userId() != null && actor.userId() > 0) {
            changeLog.setOperatorUserId(actor.userId());
            changeLog.setOperatorName(actor.username());
        } else {
            changeLog.setOperatorName("workflow");
        }
        changeLog.setReason(reason);
        changeLog.setOperatedTime(LocalDateTime.now());
        changeLogMapper.insert(changeLog);
    }

    private void finishRequest(Long tenantId, Long id, String status, String rejectReason) {
        changeRequestMapper.update(null, new LambdaUpdateWrapper<MdPartnerChangeRequest>()
                .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                .eq(MdPartnerChangeRequest::getId, id)
                .set(MdPartnerChangeRequest::getStatus, status)
                .set(rejectReason != null, MdPartnerChangeRequest::getRejectReason, rejectReason)
                .set(MdPartnerChangeRequest::getCompletedTime, LocalDateTime.now())
                .set(MdPartnerChangeRequest::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
    }

    private void validateRequiredBeforeSubmit(Long tenantId, Long partnerId, MdPartnerPolicy policy) {
        List<String> required = readStringList(policy.getRequiredBeforeSubmitJson());
        if (required.isEmpty()) {
            return;
        }
        List<String> missing = new ArrayList<>();
        for (String requirement : required) {
            switch (requirement) {
                case "LEGAL_ENTITY" -> {
                    boolean hasActiveBinding = partnerLegalEntityService.listByPartner(partnerId).stream()
                            .anyMatch(binding -> "ACTIVE".equals(binding.getCooperationStatus()));
                    if (!hasActiveBinding) {
                        missing.add("LEGAL_ENTITY");
                    }
                }
                case "REGISTERED_ADDRESS" -> {
                    boolean hasRegistered = partnerProfileService.listAddresses(partnerId).stream()
                            .anyMatch(address -> "REGISTERED".equals(address.getAddressType()));
                    if (!hasRegistered) {
                        missing.add("REGISTERED_ADDRESS");
                    }
                }
                case "TAX_PROFILE" -> {
                    if (partnerProfileService.listTaxProfiles(partnerId).isEmpty()) {
                        missing.add("TAX_PROFILE");
                    }
                }
                default -> {
                    // 未知资料项不阻断提交
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new BusinessException(409, "提交前资料不完整: " + String.join(",", missing));
        }
    }

    private boolean intersects(MdPartnerPolicy policy, Set<String> changedFields) {
        List<String> triggers = readStringList(policy.getReapprovalTriggerFieldsJson());
        return triggers.stream().anyMatch(changedFields::contains);
    }

    private Map<String, Object> snapshot(MdPartner partner, String legalEntityCode, String roleCode) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("partnerName", partner.getPartnerName());
        if (partner.getShortName() != null) {
            snapshot.put("shortName", partner.getShortName());
        }
        if (partner.getCreditCode() != null) {
            snapshot.put("creditCode", partner.getCreditCode());
        }
        snapshot.put("partnerCategory", partner.getPartnerCategory());
        snapshot.put("businessSegment", partner.getBusinessSegment());
        snapshot.put("approvalStatus", partner.getApprovalStatus());
        snapshot.put("businessStatus", partner.getBusinessStatus());
        snapshot.put("blacklisted", partner.getBlacklisted());
        MasterViews.PartnerTaxProfileVO tax = partnerProfileService.defaultTaxProfile(partner.getId());
        if (tax != null && StringUtils.hasText(tax.getTaxNo())) {
            snapshot.put("taxNo", tax.getTaxNo());
        }
        MasterViews.PartnerBankAccountVO bank = partnerProfileService.defaultBankAccount(partner.getId());
        if (bank != null && StringUtils.hasText(bank.getAccountNo())) {
            snapshot.put("bankAccountNo", bank.getAccountNo());
        }
        if (StringUtils.hasText(legalEntityCode)) {
            MasterViews.PartnerLegalEntityVO binding = partnerLegalEntityService.findBinding(
                    partner.getTenantId(), partner.getId(), legalEntityCode, roleCode);
            if (binding != null) {
                if (binding.getFinanceAccountCode() != null) {
                    snapshot.put("financeAccountCode", binding.getFinanceAccountCode());
                }
                if (binding.getPaymentTermCode() != null) {
                    snapshot.put("paymentTermCode", binding.getPaymentTermCode());
                }
            }
        }
        return snapshot;
    }

    private void applyRequestToMap(Map<String, Object> target, MasterRequests.PartnerChangeSubmitRequest request) {
        putIfPresent(target, "partnerName", request.getPartnerName());
        putIfPresent(target, "shortName", request.getShortName());
        putIfPresent(target, "creditCode", request.getCreditCode());
        putIfPresent(target, "partnerCategory", request.getPartnerCategory());
        putIfPresent(target, "businessSegment", request.getBusinessSegment());
        putIfPresent(target, "taxNo", request.getTaxNo());
        putIfPresent(target, "bankAccountNo", request.getBankAccountNo());
        putIfPresent(target, "financeAccountCode", request.getFinanceAccountCode());
        putIfPresent(target, "paymentTermCode", request.getPaymentTermCode());
        putIfPresent(target, "extSystem", request.getExtSystem());
        putIfPresent(target, "extCode", request.getExtCode());
    }

    private Map<String, Object> changesOnly(MasterRequests.PartnerChangeSubmitRequest request) {
        Map<String, Object> changes = new LinkedHashMap<>();
        applyRequestToMap(changes, request);
        return changes;
    }

    private void putIfPresent(Map<String, Object> target, String key, String value) {
        if (StringUtils.hasText(value)) {
            target.put(key, value.trim());
        }
    }

    private List<String> readStringList(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException exception) {
            log.warn("策略清单解析失败: {}", exception.getMessage());
            return List.of();
        }
    }

    private Map<String, Object> readMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (JsonProcessingException exception) {
            log.warn("快照 JSON 解析失败: {}", exception.getMessage());
            return new LinkedHashMap<>();
        }
    }

    private List<Map<String, Object>> readList(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() { });
        } catch (JsonProcessingException exception) {
            log.warn("Diff JSON 解析失败: {}", exception.getMessage());
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(500, "客商治理快照序列化失败");
        }
    }

    private MdPartner requirePartner(Long tenantId, Long partnerId) {
        MdPartner partner = partnerMapper.selectOne(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(MdPartner::getId, partnerId).last("LIMIT 1"));
        if (partner == null) {
            throw new BusinessException(404, "伙伴不存在");
        }
        return partner;
    }

    private MdPartnerChangeRequest requireChangeRequest(Long tenantId, Long id) {
        MdPartnerChangeRequest changeRequest = changeRequestMapper.selectOne(
                new LambdaQueryWrapper<MdPartnerChangeRequest>()
                        .eq(MdPartnerChangeRequest::getTenantId, tenantId)
                        .eq(MdPartnerChangeRequest::getId, id).last("LIMIT 1"));
        if (changeRequest == null) {
            throw new BusinessException(404, "变更单不存在");
        }
        return changeRequest;
    }

    private List<String> activeRoles(Long tenantId, Long partnerId) {
        return partnerRoleMapper.selectList(new LambdaQueryWrapper<MdPartnerRole>()
                        .eq(MdPartnerRole::getTenantId, tenantId)
                        .eq(MdPartnerRole::getPartnerId, partnerId)
                        .eq(MdPartnerRole::getStatus, 1))
                .stream().map(MdPartnerRole::getRoleCode).toList();
    }

    private <T> T inNewTransaction(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> action.get());
    }

    private String maskField(String fieldName, String value) {
        if (!StringUtils.hasText(value) || fieldName == null) {
            return value;
        }
        return switch (fieldName) {
            case "taxNo", "creditCode" -> MasterPiiMasker.maskTaxNo(value);
            case "bankAccountNo", "accountNo" -> MasterPiiMasker.maskBankAccount(value);
            case "registeredPhone" -> MasterPiiMasker.maskPhone(value);
            case "invoiceEmail" -> MasterPiiMasker.maskEmail(value);
            default -> value;
        };
    }

    private MasterViews.PartnerVO toPartnerVO(MdPartner partner) {
        boolean revealPii = MasterPiiMasker.canViewPii();
        return MasterViews.PartnerVO.builder()
                .id(partner.getId())
                .partnerCode(partner.getPartnerCode())
                .partnerName(partner.getPartnerName())
                .partnerType(partner.getPartnerType())
                .creditCode(revealPii ? partner.getCreditCode() : MasterPiiMasker.maskTaxNo(partner.getCreditCode()))
                .domicileType(partner.getDomicileType())
                .shortName(partner.getShortName())
                .mnemonicCode(partner.getMnemonicCode())
                .approvalStatus(partner.getApprovalStatus())
                .businessStatus(partner.getBusinessStatus())
                .blacklisted(partner.getBlacklisted())
                .isInternal(partner.getIsInternal())
                .status(partner.getStatus())
                .version(partner.getVersion())
                .roles(activeRoles(partner.getTenantId(), partner.getId()))
                .build();
    }

    private MasterViews.PartnerChangeRequestVO toVO(MdPartnerChangeRequest changeRequest) {
        boolean revealPii = MasterPiiMasker.canViewPii();
        String beforeJson = revealPii ? changeRequest.getBeforeSnapshotJson()
                : MasterPiiMasker.maskJson(objectMapper, changeRequest.getBeforeSnapshotJson());
        String afterJson = revealPii ? changeRequest.getAfterSnapshotJson()
                : MasterPiiMasker.maskJson(objectMapper, changeRequest.getAfterSnapshotJson());
        String diffJson = revealPii ? changeRequest.getDiffJson()
                : MasterPiiMasker.maskJson(objectMapper, changeRequest.getDiffJson());
        return MasterViews.PartnerChangeRequestVO.builder()
                .id(changeRequest.getId())
                .partnerId(changeRequest.getPartnerId())
                .requestNo(changeRequest.getRequestNo())
                .changeType(changeRequest.getChangeType())
                .status(changeRequest.getStatus())
                .beforeSnapshotJson(beforeJson)
                .afterSnapshotJson(afterJson)
                .diffJson(diffJson)
                .financeSupplementJson(changeRequest.getFinanceSupplementJson())
                .approvalAttempt(changeRequest.getApprovalAttempt())
                .workflowRequestId(changeRequest.getWorkflowRequestId())
                .workflowBusinessKey(changeRequest.getWorkflowBusinessKey())
                .workflowModelVersionId(changeRequest.getWorkflowModelVersionId())
                .processInstanceId(changeRequest.getProcessInstanceId())
                .workflowStartStatus(changeRequest.getWorkflowStartStatus())
                .submittedBy(changeRequest.getSubmittedBy())
                .submittedTime(changeRequest.getSubmittedTime() == null
                        ? null : changeRequest.getSubmittedTime().format(TIME_FORMATTER))
                .completedTime(changeRequest.getCompletedTime() == null
                        ? null : changeRequest.getCompletedTime().format(TIME_FORMATTER))
                .rejectReason(changeRequest.getRejectReason())
                .version(changeRequest.getVersion())
                .build();
    }

    private String normalize(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }
}
