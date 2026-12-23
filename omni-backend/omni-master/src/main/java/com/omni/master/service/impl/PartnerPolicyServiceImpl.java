package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerPolicy;
import com.omni.master.mapper.MdPartnerPolicyMapper;
import com.omni.master.service.PartnerPolicyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 客商治理策略服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartnerPolicyServiceImpl implements PartnerPolicyService {

    private final MdPartnerPolicyMapper policyMapper;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerPolicyVO> list() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return policyMapper.selectList(new LambdaQueryWrapper<MdPartnerPolicy>()
                        .eq(MdPartnerPolicy::getTenantId, tenantId)
                        .orderByAsc(MdPartnerPolicy::getBusinessSegment)
                        .orderByAsc(MdPartnerPolicy::getRoleCode)
                        .orderByAsc(MdPartnerPolicy::getPartnerCategory))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerPolicyVO create(MasterRequests.PartnerPolicyRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerPolicy policy = new MdPartnerPolicy();
        policy.setTenantId(tenantId);
        policy.setBusinessSegment(normalizeSegment(request.getBusinessSegment()));
        policy.setRoleCode(normalizeUpper(request.getRoleCode(), "ALL"));
        policy.setPartnerCategory(normalizeUpper(request.getPartnerCategory(), "ALL"));
        Long duplicate = policyMapper.selectCount(new LambdaQueryWrapper<MdPartnerPolicy>()
                .eq(MdPartnerPolicy::getTenantId, tenantId)
                .eq(MdPartnerPolicy::getBusinessSegment, policy.getBusinessSegment())
                .eq(MdPartnerPolicy::getRoleCode, policy.getRoleCode())
                .eq(MdPartnerPolicy::getPartnerCategory, policy.getPartnerCategory()));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(409, "相同匹配键的策略已存在");
        }
        policy.setApprovalMode(normalizeUpper(request.getApprovalMode(), "SINGLE_STAGE"));
        policy.setWorkflowCategory(StringUtils.hasText(request.getWorkflowCategory())
                ? request.getWorkflowCategory().trim() : "partner_onboarding");
        policy.setRequiredBeforeSubmitJson(writeJson(request.getRequiredBeforeSubmit()));
        policy.setReapprovalTriggerFieldsJson(writeJson(request.getReapprovalTriggerFields()));
        policy.setExemptInternalPartner(request.getExemptInternalPartner() == null
                ? 1 : request.getExemptInternalPartner());
        policy.setCreditControlEnabled(request.getCreditControlEnabled() == null
                ? 1 : request.getCreditControlEnabled());
        policy.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        policy.setVersion(0);
        policy.setDeleted(0);
        policyMapper.insert(policy);
        return toVO(policy);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerPolicyVO update(Long id, MasterRequests.PartnerPolicyRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerPolicy current = policyMapper.selectOne(new LambdaQueryWrapper<MdPartnerPolicy>()
                .eq(MdPartnerPolicy::getTenantId, tenantId)
                .eq(MdPartnerPolicy::getId, id).last("LIMIT 1"));
        if (current == null) {
            throw new BusinessException(404, "策略不存在");
        }
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "策略已被修改，请刷新后重试");
        }
        int updated = policyMapper.update(null, new LambdaUpdateWrapper<MdPartnerPolicy>()
                .eq(MdPartnerPolicy::getTenantId, tenantId)
                .eq(MdPartnerPolicy::getId, id)
                .eq(MdPartnerPolicy::getVersion, request.getVersion())
                .set(MdPartnerPolicy::getApprovalMode, normalizeUpper(request.getApprovalMode(), current.getApprovalMode()))
                .set(MdPartnerPolicy::getWorkflowCategory, StringUtils.hasText(request.getWorkflowCategory())
                        ? request.getWorkflowCategory().trim() : current.getWorkflowCategory())
                .set(request.getRequiredBeforeSubmit() != null, MdPartnerPolicy::getRequiredBeforeSubmitJson,
                        writeJson(request.getRequiredBeforeSubmit()))
                .set(request.getReapprovalTriggerFields() != null, MdPartnerPolicy::getReapprovalTriggerFieldsJson,
                        writeJson(request.getReapprovalTriggerFields()))
                .set(request.getExemptInternalPartner() != null, MdPartnerPolicy::getExemptInternalPartner,
                        request.getExemptInternalPartner())
                .set(request.getCreditControlEnabled() != null, MdPartnerPolicy::getCreditControlEnabled,
                        request.getCreditControlEnabled())
                .set(request.getStatus() != null, MdPartnerPolicy::getStatus, request.getStatus())
                .set(MdPartnerPolicy::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "策略已被修改，请刷新后重试");
        }
        return toVO(policyMapper.selectOne(new LambdaQueryWrapper<MdPartnerPolicy>()
                .eq(MdPartnerPolicy::getTenantId, tenantId)
                .eq(MdPartnerPolicy::getId, id).last("LIMIT 1")));
    }

    /** {@inheritDoc} */
    @Override
    public MdPartnerPolicy resolve(Long tenantId, String businessSegment, String roleCode, String partnerCategory) {
        String segment = normalizeSegment(businessSegment);
        String role = normalizeUpper(roleCode, "ALL");
        String category = normalizeUpper(partnerCategory, "ALL");
        List<MdPartnerPolicy> candidates = policyMapper.selectList(new LambdaQueryWrapper<MdPartnerPolicy>()
                .eq(MdPartnerPolicy::getTenantId, tenantId)
                .eq(MdPartnerPolicy::getStatus, 1));
        MdPartnerPolicy best = null;
        int bestScore = -1;
        for (MdPartnerPolicy policy : candidates) {
            int segmentScore = segmentScore(policy.getBusinessSegment(), segment);
            int roleScore = matchScore(policy.getRoleCode(), role);
            int categoryScore = matchScore(policy.getPartnerCategory(), category);
            if (segmentScore <= 0 || roleScore <= 0 || categoryScore <= 0) {
                continue;
            }
            int score = segmentScore * 100 + roleScore * 10 + categoryScore;
            if (score > bestScore) {
                bestScore = score;
                best = policy;
            }
        }
        if (best == null) {
            log.warn("未命中客商治理策略: tenantId={}, segment={}, role={}, category={}",
                    tenantId, segment, role, category);
        }
        return best;
    }

    private int segmentScore(String policySegment, String requested) {
        if (requested.equalsIgnoreCase(policySegment)) {
            return 3;
        }
        if ("DEFAULT".equalsIgnoreCase(policySegment)) {
            return 1;
        }
        return 0;
    }

    private int matchScore(String policyValue, String requested) {
        if (requested.equalsIgnoreCase(policyValue)) {
            return 3;
        }
        if ("ALL".equalsIgnoreCase(policyValue)) {
            return 1;
        }
        return 0;
    }

    private String normalizeSegment(String segment) {
        return StringUtils.hasText(segment) ? segment.trim().toUpperCase(Locale.ROOT) : "DEFAULT";
    }

    private String normalizeUpper(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value.trim().toUpperCase(Locale.ROOT) : defaultValue;
    }

    private String writeJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(500, "策略配置序列化失败");
        }
    }

    private List<String> readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException exception) {
            log.warn("策略 JSON 解析失败，按空清单处理: {}", exception.getMessage());
            return List.of();
        }
    }

    private MasterViews.PartnerPolicyVO toVO(MdPartnerPolicy policy) {
        return MasterViews.PartnerPolicyVO.builder()
                .id(policy.getId())
                .businessSegment(policy.getBusinessSegment())
                .roleCode(policy.getRoleCode())
                .partnerCategory(policy.getPartnerCategory())
                .approvalMode(policy.getApprovalMode())
                .workflowCategory(policy.getWorkflowCategory())
                .requiredBeforeSubmit(new ArrayList<>(readJson(policy.getRequiredBeforeSubmitJson())))
                .reapprovalTriggerFields(new ArrayList<>(readJson(policy.getReapprovalTriggerFieldsJson())))
                .exemptInternalPartner(policy.getExemptInternalPartner())
                .creditControlEnabled(policy.getCreditControlEnabled())
                .status(policy.getStatus())
                .version(policy.getVersion())
                .build();
    }
}
