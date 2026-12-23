package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.client.AuthInternalClient;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdEntityScope;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdOrgEntityMapping;
import com.omni.master.mapper.MdEntityScopeMapper;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdOrgEntityMappingMapper;
import com.omni.master.service.LegalEntityService;
import com.omni.master.service.PartnerCoreService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * ERP 法人及授权范围服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LegalEntityServiceImpl implements LegalEntityService {

    /** 组织上溯最大深度。 */
    private static final int MAX_ORG_DEPTH = 20;

    private final MdLegalEntityMapper legalEntityMapper;
    private final MdEntityScopeMapper entityScopeMapper;
    private final MdOrgEntityMappingMapper orgMappingMapper;
    private final AuthInternalClient authInternalClient;
    private final PartnerCoreService partnerCoreService;

    /** {@inheritDoc} */
    @Override
    public PageResult<MasterViews.LegalEntityVO> page(MasterRequests.LegalEntityQuery query) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<MdLegalEntity> wrapper = new LambdaQueryWrapper<MdLegalEntity>()
                .eq(MdLegalEntity::getTenantId, tenantId)
                .eq(query.getStatus() != null, MdLegalEntity::getStatus, query.getStatus())
                .and(StringUtils.hasText(query.getKeyword()), item -> item
                        .like(MdLegalEntity::getEntityCode, query.getKeyword())
                        .or().like(MdLegalEntity::getEntityName, query.getKeyword()))
                .orderByAsc(MdLegalEntity::getEntityCode);
        Page<MdLegalEntity> page = legalEntityMapper.selectPage(
                new Page<>(query.getPage(), query.getSize()), wrapper);
        List<MasterViews.LegalEntityVO> records = page.getRecords().stream()
                .map(this::toVO)
                .toList();
        return new PageResult<>(records, page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.LegalEntityVO get(Long id) {
        return toVO(requireEntity(ServiceIdentityContext.requireTenantId(), id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.LegalEntityVO create(MasterRequests.LegalEntityCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String code = request.getEntityCode().trim().toUpperCase();
        Long existing = legalEntityMapper.selectCount(new LambdaQueryWrapper<MdLegalEntity>()
                .eq(MdLegalEntity::getTenantId, tenantId)
                .eq(MdLegalEntity::getEntityCode, code));
        if (existing != null && existing > 0) {
            throw new BusinessException(409, "法人编码已存在: " + code);
        }
        MdLegalEntity entity = new MdLegalEntity();
        entity.setTenantId(tenantId);
        entity.setEntityCode(code);
        entity.setEntityName(request.getEntityName().trim());
        entity.setBaseCurrency(StringUtils.hasText(request.getBaseCurrency())
                ? request.getBaseCurrency().toUpperCase() : "CNY");
        entity.setStatus(1);
        entity.setVersion(0);
        entity.setDeleted(0);
        legalEntityMapper.insert(entity);
        List<MasterRequests.ScopeRequest> scopes = request.getScopes();
        if (scopes == null || scopes.isEmpty()) {
            MasterRequests.ScopeRequest defaultScope = new MasterRequests.ScopeRequest();
            defaultScope.setScopeCode("DEFAULT");
            defaultScope.setScopeName("默认业务范围");
            scopes = List.of(defaultScope);
        }
        Set<String> seen = new LinkedHashSet<>();
        for (MasterRequests.ScopeRequest scope : scopes) {
            String scopeCode = scope.getScopeCode().trim().toUpperCase();
            if (!seen.add(scopeCode)) {
                throw new BusinessException(400, "业务范围编码重复: " + scopeCode);
            }
            MdEntityScope record = new MdEntityScope();
            record.setTenantId(tenantId);
            record.setLegalEntityId(entity.getId());
            record.setScopeCode(scopeCode);
            record.setScopeName(scope.getScopeName().trim());
            record.setStatus(1);
            record.setVersion(0);
            record.setDeleted(0);
            entityScopeMapper.insert(record);
        }
        partnerCoreService.syncInternalPartnerForLegalEntity(entity);
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.LegalEntityVO update(Long id, MasterRequests.LegalEntityUpdateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdLegalEntity current = requireEntity(tenantId, id);
        if (!current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "法人已被修改，请刷新后重试");
        }
        String normalizedCurrency = StringUtils.hasText(request.getBaseCurrency())
                ? request.getBaseCurrency().trim().toUpperCase(java.util.Locale.ROOT)
                : current.getBaseCurrency();
        int updated = legalEntityMapper.update(null, new LambdaUpdateWrapper<MdLegalEntity>()
                .eq(MdLegalEntity::getTenantId, tenantId)
                .eq(MdLegalEntity::getId, id)
                .eq(MdLegalEntity::getVersion, request.getVersion())
                .set(MdLegalEntity::getEntityName, request.getEntityName().trim())
                .set(MdLegalEntity::getBaseCurrency, normalizedCurrency)
                .set(MdLegalEntity::getStatus, request.getStatus())
                .set(MdLegalEntity::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "法人已被修改，请刷新后重试");
        }
        MdLegalEntity latest = requireEntity(tenantId, id);
        partnerCoreService.syncInternalPartnerForLegalEntity(latest);
        return toVO(latest);
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.AuthorizedEntityVO> authorized() {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        List<Long> unitIds = ancestorUnitIds(identity.userId(), identity.tenantId());
        List<MdOrgEntityMapping> mappings = unitIds.isEmpty() ? List.of()
                : orgMappingMapper.selectList(new LambdaQueryWrapper<MdOrgEntityMapping>()
                .eq(MdOrgEntityMapping::getTenantId, identity.tenantId())
                .in(MdOrgEntityMapping::getOrgUnitId, unitIds)
                .eq(MdOrgEntityMapping::getStatus, 1));
        Set<Long> entityIds = new LinkedHashSet<>();
        mappings.forEach(mapping -> entityIds.add(mapping.getLegalEntityId()));
        boolean admin = entityIds.isEmpty() && isSuperAdmin(identity.userId(), identity.tenantId());
        List<MdLegalEntity> entities;
        if (admin) {
            entities = legalEntityMapper.selectList(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, identity.tenantId())
                    .eq(MdLegalEntity::getStatus, 1)
                    .orderByAsc(MdLegalEntity::getEntityCode));
        } else if (entityIds.isEmpty()) {
            return List.of();
        } else {
            entities = legalEntityMapper.selectList(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, identity.tenantId())
                    .in(MdLegalEntity::getId, entityIds)
                    .eq(MdLegalEntity::getStatus, 1)
                    .orderByAsc(MdLegalEntity::getEntityCode));
        }
        List<MasterViews.AuthorizedEntityVO> result = new ArrayList<>();
        for (MdLegalEntity entity : entities) {
            List<Long> mappedUnits = admin
                    ? orgMappingMapper.selectList(new LambdaQueryWrapper<MdOrgEntityMapping>()
                            .eq(MdOrgEntityMapping::getTenantId, identity.tenantId())
                            .eq(MdOrgEntityMapping::getLegalEntityId, entity.getId())
                            .eq(MdOrgEntityMapping::getStatus, 1))
                    .stream().map(MdOrgEntityMapping::getOrgUnitId).toList()
                    : mappings.stream()
                    .filter(mapping -> entity.getId().equals(mapping.getLegalEntityId()))
                    .map(MdOrgEntityMapping::getOrgUnitId).distinct().toList();
            result.add(MasterViews.AuthorizedEntityVO.builder()
                    .id(entity.getId())
                    .entityCode(entity.getEntityCode())
                    .entityName(entity.getEntityName())
                    .baseCurrency(entity.getBaseCurrency())
                    .scopes(loadScopes(identity.tenantId(), entity.getId()))
                    .orgUnitIds(mappedUnits)
                    .build());
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.LegalEntitySummaryVO internalSummary(Long tenantId, Long id) {
        return runAsInternalTenant(tenantId, () -> {
            MdLegalEntity entity = requireEntity(tenantId, id);
            List<Long> units = orgMappingMapper.selectList(new LambdaQueryWrapper<MdOrgEntityMapping>()
                            .eq(MdOrgEntityMapping::getTenantId, tenantId)
                            .eq(MdOrgEntityMapping::getLegalEntityId, id)
                            .eq(MdOrgEntityMapping::getStatus, 1))
                    .stream().map(MdOrgEntityMapping::getOrgUnitId).toList();
            return MasterViews.LegalEntitySummaryVO.builder()
                    .id(entity.getId())
                    .tenantId(entity.getTenantId())
                    .entityCode(entity.getEntityCode())
                    .entityName(entity.getEntityName())
                    .baseCurrency(entity.getBaseCurrency())
                    .status(entity.getStatus())
                    .scopes(loadScopes(tenantId, id))
                    .orgUnitIds(units)
                    .build();
        });
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasAccess(Long tenantId, Long userId, Long id) {
        return runAsInternalTenant(tenantId, () -> {
            requireEntity(tenantId, id);
            return userCanAccess(tenantId, userId, id);
        });
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasAccessByCode(Long tenantId, Long userId, String legalEntityCode) {
        return runAsInternalTenant(tenantId, () -> {
            MdLegalEntity entity = legalEntityMapper.selectOne(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, tenantId)
                    .eq(MdLegalEntity::getEntityCode, legalEntityCode)
                    .eq(MdLegalEntity::getStatus, 1)
                    .last("LIMIT 1"));
            return entity != null && userCanAccess(tenantId, userId, entity.getId());
        });
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.FinancialEntityIdentity financialAccess(Long tenantId, Long userId, String entityCode) {
        return runAsInternalTenant(tenantId, () -> {
            MdLegalEntity entity = legalEntityMapper.selectOne(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, tenantId)
                    .eq(MdLegalEntity::getEntityCode, entityCode)
                    .eq(MdLegalEntity::getStatus, 1));
            if (entity == null || loadScopes(tenantId, entity.getId()).stream()
                    .noneMatch(scope -> "FINANCE".equals(scope.getScopeCode()))
                    || !userCanAccess(tenantId, userId, entity.getId())) {
                throw new BusinessException(403, "当前用户无权访问该财务法人");
            }
            return new MasterViews.FinancialEntityIdentity(tenantId, entity.getId(), entity.getEntityCode());
        });
    }

    private boolean userCanAccess(Long tenantId, Long userId, Long id) {
        List<Long> unitIds = ancestorUnitIds(userId, tenantId);
        if (!unitIds.isEmpty()) {
            Long count = orgMappingMapper.selectCount(new LambdaQueryWrapper<MdOrgEntityMapping>()
                    .eq(MdOrgEntityMapping::getTenantId, tenantId)
                    .eq(MdOrgEntityMapping::getLegalEntityId, id)
                    .in(MdOrgEntityMapping::getOrgUnitId, unitIds)
                    .eq(MdOrgEntityMapping::getStatus, 1));
            if (count != null && count > 0) {
                return true;
            }
        }
        return isSuperAdmin(userId, tenantId);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.OrgMappingVO mapOrg(MasterRequests.OrgMappingRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireEntity(tenantId, request.getLegalEntityId());
        InternalOrgDTO org = authInternalClient.org(request.getOrgUnitId(), tenantId).getData();
        if (org == null || !tenantId.equals(org.getTenantId())) {
            throw new BusinessException(400, "组织单元不存在或不属于当前租户");
        }
        MdOrgEntityMapping existing = orgMappingMapper.selectOne(new LambdaQueryWrapper<MdOrgEntityMapping>()
                .eq(MdOrgEntityMapping::getTenantId, tenantId)
                .eq(MdOrgEntityMapping::getOrgUnitId, request.getOrgUnitId())
                .eq(MdOrgEntityMapping::getLegalEntityId, request.getLegalEntityId())
                .last("LIMIT 1"));
        if (existing != null) {
            return toMappingVO(existing);
        }
        MdOrgEntityMapping mapping = new MdOrgEntityMapping();
        mapping.setTenantId(tenantId);
        mapping.setOrgUnitId(request.getOrgUnitId());
        mapping.setLegalEntityId(request.getLegalEntityId());
        mapping.setStatus(1);
        mapping.setVersion(0);
        mapping.setDeleted(0);
        orgMappingMapper.insert(mapping);
        return toMappingVO(mapping);
    }

    @Override
    public List<String> authorizedCodes(Long tenantId, Long userId) {
        return runAsInternalTenant(tenantId, () -> {
            List<Long> unitIds = ancestorUnitIds(userId, tenantId);
            List<MdOrgEntityMapping> mappings = unitIds.isEmpty() ? List.of()
                    : orgMappingMapper.selectList(new LambdaQueryWrapper<MdOrgEntityMapping>()
                    .eq(MdOrgEntityMapping::getTenantId, tenantId)
                    .in(MdOrgEntityMapping::getOrgUnitId, unitIds)
                    .eq(MdOrgEntityMapping::getStatus, 1));
            Set<Long> entityIds = new LinkedHashSet<>();
            mappings.forEach(mapping -> entityIds.add(mapping.getLegalEntityId()));
            boolean admin = entityIds.isEmpty() && isSuperAdmin(userId, tenantId);
            if (admin) {
                return legalEntityMapper.selectList(new LambdaQueryWrapper<MdLegalEntity>()
                        .eq(MdLegalEntity::getTenantId, tenantId)
                        .eq(MdLegalEntity::getStatus, 1))
                        .stream().map(MdLegalEntity::getEntityCode).toList();
            }
            if (entityIds.isEmpty()) {
                return List.of();
            }
            return legalEntityMapper.selectList(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, tenantId)
                    .in(MdLegalEntity::getId, entityIds)
                    .eq(MdLegalEntity::getStatus, 1))
                    .stream().map(MdLegalEntity::getEntityCode).toList();
        });
    }

    private <T> T runAsInternalTenant(Long tenantId, Supplier<T> supplier) {
        return com.omni.master.security.MasterSystemScope.runAsSystem(tenantId, supplier);
    }

    private MdLegalEntity requireEntity(Long tenantId, Long id) {
        MdLegalEntity entity = legalEntityMapper.selectOne(new LambdaQueryWrapper<MdLegalEntity>()
                .eq(MdLegalEntity::getTenantId, tenantId)
                .eq(MdLegalEntity::getId, id)
                .last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(404, "法人不存在");
        }
        return entity;
    }

    private List<Long> ancestorUnitIds(Long userId, Long tenantId) {
        if (userId == null) {
            return List.of();
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        try {
            InternalOrgDTO current = authInternalClient.primaryOrg(userId, tenantId).getData();
            int depth = 0;
            while (current != null && depth++ < MAX_ORG_DEPTH && ids.add(current.getId())) {
                current = authInternalClient.parentOrg(current.getId(), tenantId).getData();
            }
        } catch (RuntimeException exception) {
            log.warn("解析用户组织范围失败，按无授权处理: userId={}, message={}", userId, exception.getMessage());
            return List.of();
        }
        return new ArrayList<>(ids);
    }

    private boolean isSuperAdmin(Long userId, Long tenantId) {
        try {
            List<String> roles = authInternalClient.userRoles(userId, tenantId).getData();
            return roles != null && roles.contains("SUPER_ADMIN");
        } catch (RuntimeException exception) {
            log.warn("查询用户角色失败，按非管理员处理: userId={}, message={}", userId, exception.getMessage());
            return false;
        }
    }

    private List<MasterViews.ScopeVO> loadScopes(Long tenantId, Long entityId) {
        return entityScopeMapper.selectList(new LambdaQueryWrapper<MdEntityScope>()
                        .eq(MdEntityScope::getTenantId, tenantId)
                        .eq(MdEntityScope::getLegalEntityId, entityId)
                        .eq(MdEntityScope::getStatus, 1)
                        .orderByAsc(MdEntityScope::getScopeCode))
                .stream()
                .map(scope -> MasterViews.ScopeVO.builder()
                        .scopeCode(scope.getScopeCode())
                        .scopeName(scope.getScopeName())
                        .build())
                .toList();
    }

    private MasterViews.LegalEntityVO toVO(MdLegalEntity entity) {
        return MasterViews.LegalEntityVO.builder()
                .id(entity.getId())
                .entityCode(entity.getEntityCode())
                .entityName(entity.getEntityName())
                .baseCurrency(entity.getBaseCurrency())
                .status(entity.getStatus())
                .version(entity.getVersion())
                .createTime(entity.getCreateTime())
                .updateTime(entity.getUpdateTime())
                .scopes(loadScopes(entity.getTenantId(), entity.getId()))
                .build();
    }

    private MasterViews.OrgMappingVO toMappingVO(MdOrgEntityMapping mapping) {
        return MasterViews.OrgMappingVO.builder()
                .id(mapping.getId())
                .orgUnitId(mapping.getOrgUnitId())
                .legalEntityId(mapping.getLegalEntityId())
                .build();
    }
}
