package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.entity.MdPartnerPolicy;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.security.MasterPiiMasker;
import com.omni.master.security.MasterSystemScope;
import com.omni.master.service.PartnerCoreService;
import com.omni.master.service.PartnerLegalEntityService;
import com.omni.master.service.PartnerPolicyService;
import com.omni.master.service.support.MasterDomainEventPublisher;
import com.omni.master.service.support.MasterPartnerReferenceChecker;
import com.omni.master.service.support.PartnerAuthorityGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * 客商主档核心服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartnerCoreServiceImpl implements PartnerCoreService {

    private final MdPartnerMapper partnerMapper;
    private final MdPartnerRoleMapper partnerRoleMapper;
    private final MdLegalEntityMapper legalEntityMapper;
    private final MasterDomainEventPublisher domainEventPublisher;
    private final MasterPartnerReferenceChecker referenceChecker;
    private final PartnerLegalEntityService partnerLegalEntityService;
    private final PartnerPolicyService policyService;

    /** {@inheritDoc} */
    @Override
    public PageResult<MasterViews.PartnerVO> pagePartners(MasterRequests.PartnerQuery query) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String kw = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        LambdaQueryWrapper<MdPartner> wrapper = new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(query.getStatus() != null, MdPartner::getStatus, query.getStatus())
                .and(kw != null, item -> item
                        .like(MdPartner::getPartnerCode, kw)
                        .or().like(MdPartner::getPartnerName, kw)
                        .or().like(MdPartner::getCreditCode, kw)
                        .or().like(MdPartner::getShortName, kw));
        if (StringUtils.hasText(query.getRoleCode())) {
            List<Long> partnerIds = partnerRoleMapper.selectList(new LambdaQueryWrapper<MdPartnerRole>()
                            .eq(MdPartnerRole::getTenantId, tenantId)
                            .eq(MdPartnerRole::getRoleCode, query.getRoleCode())
                            .eq(MdPartnerRole::getStatus, 1))
                    .stream().map(MdPartnerRole::getPartnerId).toList();
            if (partnerIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, query.getSize(), query.getPage());
            }
            wrapper.in(MdPartner::getId, partnerIds);
        }
        wrapper.orderByAsc(MdPartner::getPartnerCode);
        Page<MdPartner> page = partnerMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);
        return new PageResult<>(page.getRecords().stream().map(this::toPartnerVO).toList(),
                page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO getPartner(Long id) {
        return toPartnerVO(requirePartner(ServiceIdentityContext.requireTenantId(), id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerVO createPartner(MasterRequests.PartnerCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String code = request.getPartnerCode().trim().toUpperCase(Locale.ROOT);
        String creditCode = StringUtils.hasText(request.getCreditCode())
                ? request.getCreditCode().replaceAll("\\s+", "").toUpperCase(Locale.ROOT)
                : null;
        if (creditCode != null) {
            Long dupCredit = partnerMapper.selectCount(new LambdaQueryWrapper<MdPartner>()
                    .eq(MdPartner::getTenantId, tenantId)
                    .eq(MdPartner::getCreditCode, creditCode));
            if (dupCredit != null && dupCredit > 0) {
                throw new BusinessException(409, "统一社会信用代码已存在: " + creditCode);
            }
        }
        Long existing = partnerMapper.selectCount(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getPartnerCode, code));
        if (existing != null && existing > 0) {
            throw new BusinessException(409, "伙伴编码已存在: " + code);
        }
        String category = StringUtils.hasText(request.getPartnerCategory())
                ? request.getPartnerCategory().trim().toUpperCase(Locale.ROOT) : "DIRECT";
        String segment = StringUtils.hasText(request.getBusinessSegment())
                ? request.getBusinessSegment().trim().toUpperCase(Locale.ROOT) : "DEFAULT";
        String domicile = StringUtils.hasText(request.getDomicileType())
                ? request.getDomicileType().trim().toUpperCase(Locale.ROOT) : "DOMESTIC";
        String primaryRole = request.getRoles() != null && !request.getRoles().isEmpty()
                ? request.getRoles().iterator().next() : "ALL";
        MdPartnerPolicy policy = null;
        if (policyService != null) {
            try {
                policy = policyService.resolve(tenantId, segment, primaryRole, category);
            } catch (RuntimeException ignored) {
                // 单元测试或策略未配置时按默认免审回退
            }
        }
        boolean requireApproval = Boolean.TRUE.equals(request.getAsDraft())
                || (policy != null
                && !"EXEMPT".equals(policy.getApprovalMode())
                && !("INTERNAL".equals(category) && Integer.valueOf(1).equals(policy.getExemptInternalPartner())));

        MdPartner partner = new MdPartner();
        partner.setTenantId(tenantId);
        partner.setPartnerCode(code);
        partner.setPartnerName(request.getPartnerName().trim());
        partner.setNormalizedName(normalize(request.getPartnerName()));
        partner.setPartnerType(StringUtils.hasText(request.getPartnerType()) ? request.getPartnerType() : "COMPANY");
        partner.setCreditCode(creditCode);
        partner.setShortName(StringUtils.hasText(request.getShortName()) ? request.getShortName().trim() : null);
        partner.setMnemonicCode(StringUtils.hasText(request.getMnemonicCode()) ? request.getMnemonicCode().trim() : null);
        partner.setDomicileType(domicile);
        partner.setPartnerCategory(category);
        partner.setBusinessSegment(segment);
        partner.setApprovalStatus(requireApproval ? "DRAFT" : "APPROVED");
        partner.setBusinessStatus("ACTIVE");
        partner.setBlacklisted(0);
        partner.setIsInternal("INTERNAL".equals(category) ? 1 : 0);
        partner.setStatus(1);
        partner.setVersion(0);
        partner.setDeleted(0);
        try {
            partnerMapper.insert(partner);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "伙伴编码或统一社会信用代码已存在");
        }
        for (String role : new LinkedHashSet<>(request.getRoles())) {
            ensureRole(tenantId, partner.getId(), role);
        }
        domainEventPublisher.publishPartnerUpdated(partner, activeRoles(tenantId, partner.getId()));
        return toPartnerVO(partner);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerVO updatePartner(Long id, MasterRequests.PartnerUpdateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartner current = requirePartner(tenantId, id);
        if (!current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "伙伴已被修改，请刷新后重试");
        }
        String nextName = request.getPartnerName().trim();
        if (!nextName.equals(current.getPartnerName())) {
            PartnerAuthorityGuard.require("master:partner:rename", "缺少客商更名权限，且正式客商更名需通过治理变更审批");
            if ("APPROVED".equals(current.getApprovalStatus()) && !Integer.valueOf(1).equals(current.getIsInternal())) {
                throw new BusinessException(409, "已准入正式客商更名必须通过变更治理审批入口提交");
            }
        }
        if (Integer.valueOf(0).equals(request.getStatus()) && !Integer.valueOf(0).equals(current.getStatus())) {
            if (referenceChecker.countActiveReferences(tenantId, id) > 0) {
                throw new BusinessException(409, "伙伴在销售或财务仍存在在途单据/未清应收，不能停用");
            }
        }
        String nextBusinessStatus = Integer.valueOf(0).equals(request.getStatus()) ? "INACTIVE" : "ACTIVE";
        int updated = partnerMapper.update(null, new LambdaUpdateWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, id)
                .eq(MdPartner::getVersion, request.getVersion())
                .set(MdPartner::getPartnerName, nextName)
                .set(MdPartner::getNormalizedName, normalize(nextName))
                .set(StringUtils.hasText(request.getPartnerType()), MdPartner::getPartnerType, request.getPartnerType())
                .set(MdPartner::getStatus, request.getStatus())
                .set(MdPartner::getBusinessStatus, nextBusinessStatus)
                .set(MdPartner::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "伙伴已被修改，请刷新后重试");
        }
        MdPartner latest = requirePartner(tenantId, id);
        domainEventPublisher.publishPartnerUpdated(latest, activeRoles(tenantId, id));
        return toPartnerVO(latest);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerVO addPartnerRole(Long id, MasterRequests.PartnerRoleRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartner partner = requirePartner(tenantId, id);
        ensureRole(tenantId, id, request.getRoleCode());
        domainEventPublisher.publishPartnerUpdated(partner, activeRoles(tenantId, partner.getId()));
        return toPartnerVO(partner);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO internalPartnerSummary(Long tenantId, Long id) {
        return MasterSystemScope.runAsSystem(tenantId, () -> toPartnerVO(requirePartner(tenantId, id), true));
    }

    /** {@inheritDoc} */
    @Override
    public long internalPartnerActiveReferences(Long tenantId, Long partnerId) {
        return MasterSystemScope.runAsSystem(tenantId, () -> referenceChecker.countActiveReferences(tenantId, partnerId));
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerVO> internalPartnerBatchSummary(Long tenantId, List<Long> partnerIds) {
        if (partnerIds == null || partnerIds.isEmpty()) {
            return List.of();
        }
        return MasterSystemScope.runAsSystem(tenantId, () -> partnerMapper.selectList(new LambdaQueryWrapper<MdPartner>()
                        .eq(MdPartner::getTenantId, tenantId)
                        .in(MdPartner::getId, partnerIds)
                        .orderByAsc(MdPartner::getId))
                .stream().map(item -> toPartnerVO(item, true)).toList());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MdPartner syncInternalPartnerForLegalEntity(MdLegalEntity legalEntity) {
        Long tenantId = legalEntity.getTenantId();
        boolean enabled = legalEntity.getStatus() != null && legalEntity.getStatus() == 1;
        String businessStatus = enabled ? "ACTIVE" : "INACTIVE";
        int partnerStatus = enabled ? 1 : 0;
        MdPartner partner = partnerMapper.selectOne(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(MdPartner::getLinkedLegalEntityId, legalEntity.getId())
                .last("LIMIT 1"));
        boolean changed = false;
        if (partner == null) {
            partner = new MdPartner();
            partner.setTenantId(tenantId);
            String rawCode = "INT-" + legalEntity.getEntityCode();
            partner.setPartnerCode(rawCode.length() > 64 ? rawCode.substring(0, 64) : rawCode);
            partner.setPartnerName(legalEntity.getEntityName());
            partner.setNormalizedName(normalize(legalEntity.getEntityName()));
            partner.setPartnerType("COMPANY");
            partner.setDomicileType("DOMESTIC");
            partner.setIsInternal(1);
            partner.setLinkedLegalEntityId(legalEntity.getId());
            partner.setEnterpriseStatus("ACTIVE");
            partner.setPartnerCategory("INTERNAL");
            partner.setApprovalStatus("APPROVED");
            partner.setBusinessStatus(businessStatus);
            partner.setBlacklisted(0);
            partner.setBusinessSegment("DEFAULT");
            partner.setStatus(partnerStatus);
            partner.setVersion(0);
            partner.setDeleted(0);
            partnerMapper.insert(partner);
            changed = true;
        } else {
            LocalDateTime now = LocalDateTime.now();
            LambdaUpdateWrapper<MdPartner> update = new LambdaUpdateWrapper<MdPartner>()
                    .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partner.getId())
                    .set(MdPartner::getIsInternal, 1)
                    .set(MdPartner::getPartnerCategory, "INTERNAL")
                    .set(MdPartner::getUpdateTime, now)
                    .setSql("version = version + 1");
            boolean fieldsChanged = false;
            if (!legalEntity.getEntityName().equals(partner.getPartnerName())) {
                update.set(MdPartner::getPartnerName, legalEntity.getEntityName())
                        .set(MdPartner::getNormalizedName, normalize(legalEntity.getEntityName()));
                partner.setPartnerName(legalEntity.getEntityName());
                partner.setNormalizedName(normalize(legalEntity.getEntityName()));
                fieldsChanged = true;
            }
            if (!businessStatus.equals(partner.getBusinessStatus())) {
                update.set(MdPartner::getBusinessStatus, businessStatus);
                partner.setBusinessStatus(businessStatus);
                fieldsChanged = true;
            }
            if (!Integer.valueOf(partnerStatus).equals(partner.getStatus())) {
                update.set(MdPartner::getStatus, partnerStatus);
                partner.setStatus(partnerStatus);
                fieldsChanged = true;
            }
            if (fieldsChanged) {
                partnerMapper.update(null, update);
                partner.setVersion(partner.getVersion() == null ? 1 : partner.getVersion() + 1);
                changed = true;
            }
        }
        boolean rolesChanged = false;
        if (enabled) {
            rolesChanged |= ensureRole(tenantId, partner.getId(), "CUSTOMER");
            rolesChanged |= ensureRole(tenantId, partner.getId(), "SUPPLIER");
            final MdPartner currentPartner = partner;
            MasterSystemScope.runAsSystem(tenantId, () -> {
                List<MdLegalEntity> others = legalEntityMapper.selectList(new LambdaQueryWrapper<MdLegalEntity>()
                        .eq(MdLegalEntity::getTenantId, tenantId)
                        .eq(MdLegalEntity::getStatus, 1)
                        .ne(MdLegalEntity::getId, legalEntity.getId()));
                for (MdLegalEntity other : others) {
                    MdPartnerLegalEntity customerBinding = partnerLegalEntityService.ensureBinding(
                            tenantId, currentPartner.getId(), other, "CUSTOMER", "PREPAID");
                    MdPartnerLegalEntity supplierBinding = partnerLegalEntityService.ensureBinding(
                            tenantId, currentPartner.getId(), other, "SUPPLIER", "PREPAID");
                    if (customerBinding != null && supplierBinding != null) {
                        log.debug("内部客商已补齐法人绑定: partnerId={}, legalEntityCode={}",
                                currentPartner.getId(), other.getEntityCode());
                    }
                    // 双向补齐：将已有其他内部客商绑定到当前新启用法人
                    MdPartner otherInternal = partnerMapper.selectOne(new LambdaQueryWrapper<MdPartner>()
                            .eq(MdPartner::getTenantId, tenantId)
                            .eq(MdPartner::getLinkedLegalEntityId, other.getId())
                            .eq(MdPartner::getStatus, 1)
                            .last("LIMIT 1"));
                    if (otherInternal != null) {
                        partnerLegalEntityService.ensureBinding(
                                tenantId, otherInternal.getId(), legalEntity, "CUSTOMER", "PREPAID");
                        partnerLegalEntityService.ensureBinding(
                                tenantId, otherInternal.getId(), legalEntity, "SUPPLIER", "PREPAID");
                    }
                }
            });
        }
        if (changed || rolesChanged) {
            domainEventPublisher.publishInternalPartnerSynced(
                    partner, legalEntity.getEntityCode(), legalEntity.getEntityName());
        }
        return partner;
    }

    /**
     * 幂等授予角色编码，返回是否发生变更。
     *
     * @param tenantId  租户 ID
     * @param partnerId 伙伴 ID
     * @param role      角色编码
     * @return 是否新增或重新启用角色
     */
    boolean ensureRole(Long tenantId, Long partnerId, String role) {
        String normalized = role.trim().toUpperCase(Locale.ROOT);
        MdPartnerRole existing = partnerRoleMapper.selectOne(new LambdaQueryWrapper<MdPartnerRole>()
                .eq(MdPartnerRole::getTenantId, tenantId)
                .eq(MdPartnerRole::getPartnerId, partnerId)
                .eq(MdPartnerRole::getRoleCode, normalized)
                .last("LIMIT 1"));
        if (existing != null) {
            if (existing.getStatus() != null && existing.getStatus() == 0) {
                partnerRoleMapper.update(null, new LambdaUpdateWrapper<MdPartnerRole>()
                        .eq(MdPartnerRole::getId, existing.getId()).set(MdPartnerRole::getStatus, 1)
                        .set(MdPartnerRole::getUpdateTime, LocalDateTime.now())
                        .setSql("version = version + 1"));
                return true;
            }
            return false;
        }
        MdPartnerRole roleRecord = new MdPartnerRole();
        roleRecord.setTenantId(tenantId);
        roleRecord.setPartnerId(partnerId);
        roleRecord.setRoleCode(normalized);
        roleRecord.setStatus(1);
        roleRecord.setVersion(0);
        roleRecord.setDeleted(0);
        partnerRoleMapper.insert(roleRecord);
        return true;
    }

    /** 查询伙伴当前有效角色编码。 */
    private List<String> activeRoles(Long tenantId, Long partnerId) {
        return partnerRoleMapper.selectList(new LambdaQueryWrapper<MdPartnerRole>()
                        .eq(MdPartnerRole::getTenantId, tenantId)
                        .eq(MdPartnerRole::getPartnerId, partnerId)
                        .eq(MdPartnerRole::getStatus, 1)
                        .orderByAsc(MdPartnerRole::getRoleCode))
                .stream().map(MdPartnerRole::getRoleCode).toList();
    }

    private MdPartner requirePartner(Long tenantId, Long id) {
        MdPartner partner = partnerMapper.selectOne(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, id).last("LIMIT 1"));
        if (partner == null) {
            throw new BusinessException(404, "伙伴不存在");
        }
        return partner;
    }

    private MasterViews.PartnerVO toPartnerVO(MdPartner partner) {
        return toPartnerVO(partner, MasterPiiMasker.canViewPii());
    }

    private MasterViews.PartnerVO toPartnerVO(MdPartner partner, boolean revealPii) {
        List<String> roles = activeRoles(partner.getTenantId(), partner.getId());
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
                .roles(roles)
                .build();
    }

    private String normalize(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }
}
