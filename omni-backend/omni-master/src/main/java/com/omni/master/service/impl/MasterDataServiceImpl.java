package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.finance.InventoryOpeningContracts;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdMatchReview;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerRole;
import com.omni.master.entity.MdSku;
import com.omni.master.entity.MdSourceMapping;
import com.omni.master.entity.MdUnitConversion;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdMatchReviewMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerRoleMapper;
import com.omni.master.mapper.MdSkuMapper;
import com.omni.master.mapper.MdSourceMappingMapper;
import com.omni.master.mapper.MdUnitConversionMapper;
import com.omni.master.service.MasterDataService;
import com.omni.master.service.support.MasterDomainEventPublisher;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * SKU、伙伴、单位换算与旧来源映射服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MasterDataServiceImpl implements MasterDataService {

    private final MdLegalEntityMapper legalEntityMapper;
    private final MdSkuMapper skuMapper;
    private final MdUnitConversionMapper conversionMapper;
    private final MdPartnerMapper partnerMapper;
    private final MdPartnerRoleMapper partnerRoleMapper;
    private final MdSourceMappingMapper sourceMappingMapper;
    private final MdMatchReviewMapper matchReviewMapper;
    private final MasterDomainEventPublisher domainEventPublisher;
    private final PartnerCoreService partnerCoreService;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<MasterViews.SkuVO> pageSkus(MasterRequests.SkuQuery query) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LambdaQueryWrapper<MdSku> wrapper = new LambdaQueryWrapper<MdSku>()
                .eq(MdSku::getTenantId, tenantId)
                .eq(query.getStatus() != null, MdSku::getStatus, query.getStatus())
                .and(StringUtils.hasText(query.getKeyword()), item -> item
                        .like(MdSku::getSkuCode, query.getKeyword())
                        .or().like(MdSku::getSkuName, query.getKeyword()))
                .orderByAsc(MdSku::getSkuCode);
        Page<MdSku> page = skuMapper.selectPage(new Page<>(query.getPage(), query.getSize()), wrapper);
        return new PageResult<>(page.getRecords().stream().map(this::toSkuVO).toList(),
                page.getTotal(), page.getSize(), page.getCurrent());
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.SkuVO getSku(Long id) {
        return toSkuVO(requireSku(ServiceIdentityContext.requireTenantId(), id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.SkuVO createSku(MasterRequests.SkuCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String code = request.getSkuCode().trim().toUpperCase(Locale.ROOT);
        Long existing = skuMapper.selectCount(new LambdaQueryWrapper<MdSku>()
                .eq(MdSku::getTenantId, tenantId).eq(MdSku::getSkuCode, code));
        if (existing != null && existing > 0) {
            throw new BusinessException(409, "SKU 编码已存在: " + code);
        }
        MdSku sku = new MdSku();
        sku.setTenantId(tenantId);
        sku.setSkuCode(code);
        sku.setSkuName(request.getSkuName().trim());
        sku.setBaseUnit(normalizeUpperCode(request.getBaseUnit()));
        sku.setCategoryCode(normalizeOptionalUpperCode(request.getCategoryCode()));
        sku.setStatus(1);
        sku.setVersion(0);
        sku.setDeleted(0);
        skuMapper.insert(sku);
        if (request.getConversions() != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (MasterRequests.UnitConversionRequest conversion : request.getConversions()) {
                String from = normalizeUpperCode(conversion.getFromUnit());
                String to = normalizeUpperCode(conversion.getToUnit());
                if (from.equals(to) || !seen.add(from + ">" + to)) {
                    throw new BusinessException(400, "单位换算重复或单位相同: " + from + ">" + to);
                }
                insertConversion(tenantId, sku.getId(), from, to, conversion.getFactor());
            }
        }
        return toSkuVO(sku);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.SkuVO updateSku(Long id, MasterRequests.SkuUpdateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdSku current = requireSku(tenantId, id);
        if (!current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "SKU 已被修改，请刷新后重试");
        }
        int updated = skuMapper.update(null, new LambdaUpdateWrapper<MdSku>()
                .eq(MdSku::getTenantId, tenantId).eq(MdSku::getId, id)
                .eq(MdSku::getVersion, request.getVersion())
                .set(MdSku::getSkuName, request.getSkuName().trim())
                .set(MdSku::getBaseUnit, normalizeUpperCode(request.getBaseUnit()))
                .set(MdSku::getCategoryCode, normalizeOptionalUpperCode(request.getCategoryCode()))
                .set(MdSku::getStatus, request.getStatus())
                .set(MdSku::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "SKU 已被修改，请刷新后重试");
        }
        return toSkuVO(requireSku(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.SkuVO disableSku(Long id, Integer version) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdSku current = requireSku(tenantId, id);
        if (version == null || !current.getVersion().equals(version)) {
            throw new BusinessException(409, "SKU 已被修改，请刷新后重试");
        }
        skuMapper.update(null, new LambdaUpdateWrapper<MdSku>()
                .eq(MdSku::getTenantId, tenantId).eq(MdSku::getId, id)
                .eq(MdSku::getVersion, version)
                .set(MdSku::getStatus, 0)
                .set(MdSku::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        return toSkuVO(requireSku(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.SkuVO addConversion(Long skuId, MasterRequests.UnitConversionRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdSku sku = requireSku(tenantId, skuId);
        String from = normalizeUpperCode(request.getFromUnit());
        String to = normalizeUpperCode(request.getToUnit());
        if (from.equals(to)) {
            throw new BusinessException(400, "源单位与目标单位不能相同");
        }
        Long existing = conversionMapper.selectCount(new LambdaQueryWrapper<MdUnitConversion>()
                .eq(MdUnitConversion::getTenantId, tenantId)
                .eq(MdUnitConversion::getSkuId, skuId)
                .eq(MdUnitConversion::getFromUnit, from)
                .eq(MdUnitConversion::getToUnit, to));
        if (existing != null && existing > 0) {
            throw new BusinessException(409, "单位换算已存在");
        }
        insertConversion(tenantId, skuId, from, to, request.getFactor());
        return toSkuVO(sku);
    }

    /** 标准化必填编码字段（去空格并转大写）。 */
    private String normalizeUpperCode(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    /** 标准化可选编码字段（空白转为 null，非空转大写）。 */
    private String normalizeOptionalUpperCode(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.SkuVO internalSkuSummary(Long tenantId, Long id) {
        return com.omni.master.security.MasterSystemScope.runAsSystem(tenantId, () -> toSkuVO(requireSku(tenantId, id)));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public MasterViews.InventoryIdentityVO internalInventoryIdentity(
            Long tenantId, String legalEntityCode, String skuCode) {
        return runAsInternalTenant(tenantId, () -> {
            MdLegalEntity entity = legalEntityMapper.selectOne(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, tenantId)
                    .eq(MdLegalEntity::getEntityCode, legalEntityCode)
                    .eq(MdLegalEntity::getStatus, 1));
            MdSku sku = skuMapper.selectOne(new LambdaQueryWrapper<MdSku>()
                    .eq(MdSku::getTenantId, tenantId)
                    .eq(MdSku::getSkuCode, skuCode)
                    .eq(MdSku::getStatus, 1));
            var identity = MasterViews.InventoryIdentityVO.builder().tenantId(tenantId);
            if (entity != null) {
                identity.legalEntityId(entity.getId()).legalEntityCode(entity.getEntityCode())
                        .baseCurrency(entity.getBaseCurrency());
            }
            if (sku != null) {
                identity.skuId(sku.getId()).skuCode(sku.getSkuCode());
            }
            return identity.build();
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public InventoryOpeningContracts.MasterScope internalInventoryOpeningScope(Long tenantId, String legalEntityCode,
                                                                                List<String> skuCodes) {
        return runAsInternalTenant(tenantId, () -> {
            MdLegalEntity entity = legalEntityMapper.selectOne(new LambdaQueryWrapper<MdLegalEntity>()
                    .eq(MdLegalEntity::getTenantId, tenantId)
                    .eq(MdLegalEntity::getEntityCode, legalEntityCode)
                    .eq(MdLegalEntity::getStatus, 1));
            if (entity == null) {
                throw new BusinessException(404, "期初法人不存在或已停用");
            }
            var skus = skuMapper.selectList(new LambdaQueryWrapper<MdSku>()
                            .eq(MdSku::getTenantId, tenantId)
                            .in(MdSku::getSkuCode, skuCodes)
                            .eq(MdSku::getStatus, 1))
                    .stream().map(sku -> new InventoryOpeningContracts.Sku(sku.getId(), sku.getSkuCode(), sku.getBaseUnit()))
                    .toList();
            return new InventoryOpeningContracts.MasterScope(tenantId, entity.getId(), entity.getEntityCode(),
                    entity.getBaseCurrency(), skus);
        });
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<MasterViews.PartnerVO> pagePartners(MasterRequests.PartnerQuery query) {
        return partnerCoreService.pagePartners(query);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO getPartner(Long id) {
        return partnerCoreService.getPartner(id);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO createPartner(MasterRequests.PartnerCreateRequest request) {
        return partnerCoreService.createPartner(request);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO updatePartner(Long id, MasterRequests.PartnerUpdateRequest request) {
        return partnerCoreService.updatePartner(id, request);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO addPartnerRole(Long id, MasterRequests.PartnerRoleRequest request) {
        return partnerCoreService.addPartnerRole(id, request);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerVO internalPartnerSummary(Long tenantId, Long id) {
        return partnerCoreService.internalPartnerSummary(tenantId, id);
    }

    /** {@inheritDoc} */
    @Override
    public long internalPartnerActiveReferences(Long tenantId, Long partnerId) {
        return partnerCoreService.internalPartnerActiveReferences(tenantId, partnerId);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.ImportResultVO importSources(MasterRequests.SourceImportRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        List<MasterViews.ImportItemVO> items = new ArrayList<>();
        int created = 0;
        int mapped = 0;
        int updated = 0;
        int replayed = 0;
        int reviews = 0;
        for (MasterRequests.SourceRecord record : request.getRecords()) {
            validateSource(record);
            String targetType = targetType(record.getSourceType());
            MdSourceMapping existing = findMapping(tenantId, record);
            if (existing != null) {
                if (!targetType.equals(existing.getTargetType())) {
                    recordReview(tenantId, record, List.of(), "来源键已映射到不同目标类型");
                    reviews++;
                    items.add(item(record, "REVIEW", existing.getTargetType(), existing.getTargetId()));
                    continue;
                }
                if ("PARTNER".equals(targetType)) {
                    MdPartner mappedPartner = findPartner(tenantId, existing.getTargetId());
                    if (mappedPartner == null) {
                        recordReview(tenantId, record, List.of(), "映射目标伙伴不存在");
                        reviews++;
                        items.add(item(record, "REVIEW", targetType, existing.getTargetId()));
                        continue;
                    }
                    String outcome = syncMappedPartner(tenantId, record, mappedPartner);
                    switch (outcome) {
                        case "UPDATED" -> updated++;
                        case "REVIEW" -> reviews++;
                        default -> replayed++;
                    }
                    items.add(item(record, outcome, targetType, mappedPartner.getId()));
                    continue;
                }
                replayed++;
                items.add(item(record, "REPLAY", targetType, existing.getTargetId()));
                continue;
            }
            if ("SKU".equals(targetType)) {
                MdSku sku = findSkuByCode(tenantId, record.getSourceCode());
                boolean isNew = sku == null;
                if (isNew) {
                    sku = new MdSku();
                    sku.setTenantId(tenantId);
                    sku.setSkuCode(record.getSourceCode().trim().toUpperCase(Locale.ROOT));
                    sku.setSkuName(record.getSourceName().trim());
                    sku.setBaseUnit(StringUtils.hasText(record.getUnit()) ? record.getUnit().trim() : "");
                    sku.setStatus(1);
                    sku.setVersion(0);
                    sku.setDeleted(0);
                    skuMapper.insert(sku);
                    created++;
                } else {
                    mapped++;
                }
                insertMapping(tenantId, record, "SKU", sku.getId());
                items.add(item(record, isNew ? "CREATED" : "MAPPED", "SKU", sku.getId()));
                continue;
            }
            List<MdPartner> candidates = findPartnersByNormalizedName(tenantId, normalize(record.getSourceName()));
            PartnerResolution resolution = resolvePartner(tenantId, record, candidates);
            if (resolution.reviewReason() != null) {
                recordReview(tenantId, record, resolution.candidates(), resolution.reviewReason());
                reviews++;
                items.add(item(record, "REVIEW", "PARTNER", null));
                continue;
            }
            MdPartner partner = resolution.partner();
            ensureRole(tenantId, partner.getId(), roleOf(record));
            insertMapping(tenantId, record, "PARTNER", partner.getId());
            if (resolution.created()) {
                created++;
                items.add(item(record, "CREATED", "PARTNER", partner.getId()));
            } else {
                mapped++;
                items.add(item(record, "MAPPED", "PARTNER", partner.getId()));
            }
        }
        return MasterViews.ImportResultVO.builder()
                .total(items.size()).created(created).mapped(mapped).updated(updated)
                .replayed(replayed).reviews(reviews)
                .items(items).build();
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.MatchReviewVO> listReviews(String status) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return matchReviewMapper.selectList(new LambdaQueryWrapper<MdMatchReview>()
                        .eq(MdMatchReview::getTenantId, tenantId)
                        .eq(StringUtils.hasText(status), MdMatchReview::getStatus, status)
                        .orderByAsc(MdMatchReview::getId))
                .stream().map(this::toReviewVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.MatchReviewVO resolveReview(Long id, MasterRequests.ReviewResolveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdMatchReview review = matchReviewMapper.selectOne(new LambdaQueryWrapper<MdMatchReview>()
                .eq(MdMatchReview::getTenantId, tenantId).eq(MdMatchReview::getId, id).last("LIMIT 1"));
        if (review == null) {
            throw new BusinessException(404, "复核记录不存在");
        }
        if (!"PENDING".equals(review.getStatus())) {
            throw new BusinessException(409, "复核记录已处理");
        }
        String targetType = targetType(review.getSourceType());
        if ("SKU".equals(targetType)) {
            requireSku(tenantId, request.getTargetId());
        } else {
            MdPartner partner = requirePartner(tenantId, request.getTargetId());
            ensureRole(tenantId, partner.getId(), "CUSTOMER".equals(review.getSourceType()) ? "CUSTOMER" : "SUPPLIER");
        }
        MdSourceMapping mapping = findMapping(tenantId, review.getSourceDomain(), review.getSourceType(), review.getSourceId());
        if (mapping == null) {
            mapping = new MdSourceMapping();
            mapping.setTenantId(tenantId);
            mapping.setSourceDomain(review.getSourceDomain());
            mapping.setSourceType(review.getSourceType());
            mapping.setSourceId(review.getSourceId());
            mapping.setTargetType(targetType);
            mapping.setTargetId(request.getTargetId());
            mapping.setStatus("ACTIVE");
            mapping.setVersion(0);
            mapping.setDeleted(0);
            sourceMappingMapper.insert(mapping);
        } else {
            if (!targetType.equals(mapping.getTargetType())) {
                throw new BusinessException(409, "来源键已映射到不同目标类型");
            }
            sourceMappingMapper.update(null, new LambdaUpdateWrapper<MdSourceMapping>()
                    .eq(MdSourceMapping::getTenantId, tenantId).eq(MdSourceMapping::getId, mapping.getId())
                    .set(MdSourceMapping::getTargetId, request.getTargetId())
                    .set(MdSourceMapping::getStatus, "ACTIVE")
                    .set(MdSourceMapping::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
        }
        matchReviewMapper.update(null, new LambdaUpdateWrapper<MdMatchReview>()
                .eq(MdMatchReview::getTenantId, tenantId).eq(MdMatchReview::getId, id)
                .set(MdMatchReview::getStatus, "RESOLVED")
                .set(MdMatchReview::getReason, StringUtils.hasText(request.getNote())
                        ? request.getNote().trim() : review.getReason())
                .set(MdMatchReview::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        review.setStatus("RESOLVED");
        return toReviewVO(review);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.SourceMappingVO resolveSource(String domain, String type, String sourceId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdSourceMapping mapping = findMapping(tenantId, domain, type, sourceId);
        if (mapping == null || !"ACTIVE".equals(mapping.getStatus())) {
            throw new BusinessException(404, "来源映射不存在");
        }
        return toMappingVO(mapping);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.SourceMappingVO internalResolveSource(Long tenantId, String domain, String type, String sourceId) {
        return runAsInternalTenant(tenantId, () -> {
            MdSourceMapping mapping = findMapping(tenantId, domain, type, sourceId);
            if (mapping == null || !"ACTIVE".equals(mapping.getStatus())) {
                throw new BusinessException(404, "来源映射不存在");
            }
            return toMappingVO(mapping);
        });
    }

    /**
     * 同步已映射伙伴：来源更名或补录信用代码时更新主体；上游停拉黑/删除时停用对应角色，并写Outbox 事件     *
     * @param tenantId 租户 ID
     * @param record   来源记录
     * @param partner  当前映射的伙     * @return {@code UPDATED}、{@code REPLAY} {@code REVIEW}
     */
    private String syncMappedPartner(Long tenantId, MasterRequests.SourceRecord record, MdPartner partner) {
        String incomingCode = normalizeCreditCode(record.getTaxNo());
        String currentCode = normalizeCreditCode(partner.getCreditCode());
        if (incomingCode != null && currentCode != null && !incomingCode.equals(currentCode)) {
            recordReview(tenantId, record, List.of(partner), "来源信用代码与已映射伙伴不一致");
            return "REVIEW";
        }
        if (incomingCode != null && !incomingCode.equals(currentCode)) {
            MdPartner codeOwner = findPartnersByCreditCode(tenantId, incomingCode).stream()
                    .filter(item -> !item.getId().equals(partner.getId()))
                    .findFirst().orElse(null);
            if (codeOwner != null) {
                recordReview(tenantId, record, List.of(partner, codeOwner), "来源信用代码已被其他伙伴占用");
                return "REVIEW";
            }
        }
        String incomingName = record.getSourceName().trim();
        boolean changed = false;
        LambdaUpdateWrapper<MdPartner> update = new LambdaUpdateWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partner.getId())
                .set(MdPartner::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1");
        if (!incomingName.equals(partner.getPartnerName())) {
            update.set(MdPartner::getPartnerName, incomingName)
                    .set(MdPartner::getNormalizedName, normalize(incomingName));
            partner.setPartnerName(incomingName);
            partner.setNormalizedName(normalize(incomingName));
            changed = true;
        }
        if (incomingCode != null && !incomingCode.equals(currentCode)) {
            update.set(MdPartner::getCreditCode, incomingCode);
            partner.setCreditCode(incomingCode);
            changed = true;
        }
        if (record.getBlacklisted() != null
                && !java.util.Objects.equals(record.getBlacklisted(), partner.getBlacklisted())) {
            update.set(MdPartner::getBlacklisted, record.getBlacklisted());
            partner.setBlacklisted(record.getBlacklisted());
            changed = true;
        }
        String role = roleOf(record);
        boolean roleChanged = isUpstreamInactive(record)
                ? disableRole(tenantId, partner.getId(), role)
                : ensureRole(tenantId, partner.getId(), role);
        if (changed) {
            partnerMapper.update(null, update);
        }
        if (changed || roleChanged) {
            partner.setVersion(partner.getVersion() == null ? 1 : partner.getVersion() + 1);
            domainEventPublisher.publishPartnerUpdated(partner, activeRoles(tenantId, partner.getId()));
            return "UPDATED";
        }
        return "REPLAY";
    }

    /**
     * 解析新来源应归并或创建的伙伴（信用代码优先，其次归一化名称，冲突一律转人工复核）     *
     * @param tenantId   租户 ID
     * @param record     来源记录
     * @param nameOwners 同名候选伙     * @return 伙伴归并结果
     */
    private PartnerResolution resolvePartner(Long tenantId, MasterRequests.SourceRecord record,
                                             List<MdPartner> nameOwners) {
        String incomingCode = normalizeCreditCode(record.getTaxNo());
        String normalizedName = normalize(record.getSourceName());
        if (incomingCode != null) {
            List<MdPartner> codeOwners = findPartnersByCreditCode(tenantId, incomingCode);
            if (codeOwners.size() > 1) {
                return PartnerResolution.reviewed("信用代码对应多个伙伴候选", codeOwners);
            }
            if (codeOwners.size() == 1) {
                return PartnerResolution.resolved(codeOwners.get(0));
            }
            if (nameOwners.size() > 1) {
                return PartnerResolution.reviewed("同名伙伴存在多个候选", nameOwners);
            }
            if (nameOwners.size() == 1) {
                MdPartner candidate = nameOwners.get(0);
                if (normalizeCreditCode(candidate.getCreditCode()) != null) {
                    return PartnerResolution.reviewed("同名伙伴已占用其他信用代码", nameOwners);
                }
                fillCreditCode(tenantId, candidate, incomingCode);
                return PartnerResolution.resolved(candidate);
            }
            return resolvePartnerBySourceCode(tenantId, record, incomingCode, normalizedName);
        }
        if (nameOwners.size() > 1) {
            return PartnerResolution.reviewed("同名伙伴存在多个候选", nameOwners);
        }
        if (nameOwners.size() == 1) {
            return PartnerResolution.resolved(nameOwners.get(0));
        }
        return resolvePartnerBySourceCode(tenantId, record, null, normalizedName);
    }

    /**
     * 无信用代码或信用代码未命中时按来源编码归并，编码已被其他主体占用则转人工复核     *
     * @param tenantId       租户 ID
     * @param record         来源记录
     * @param incomingCode   规范化信用代码，可为     * @param normalizedName 归一化名     * @return 伙伴归并结果
     */
    private PartnerResolution resolvePartnerBySourceCode(Long tenantId, MasterRequests.SourceRecord record,
                                                         String incomingCode, String normalizedName) {
        MdPartner codeOwner = findPartnerByCode(tenantId, record.getSourceCode());
        if (codeOwner != null) {
            if (!normalizedName.equals(codeOwner.getNormalizedName())) {
                return PartnerResolution.reviewed("来源编码已被不同主体占用", List.of(codeOwner));
            }
            String ownerCode = normalizeCreditCode(codeOwner.getCreditCode());
            if (incomingCode != null && ownerCode != null && !incomingCode.equals(ownerCode)) {
                return PartnerResolution.reviewed("来源编码对应伙伴已占用其他信用代码", List.of(codeOwner));
            }
            if (incomingCode != null && ownerCode == null) {
                fillCreditCode(tenantId, codeOwner, incomingCode);
            }
            return PartnerResolution.resolved(codeOwner);
        }
        MdPartner partner = new MdPartner();
        partner.setTenantId(tenantId);
        partner.setPartnerCode(record.getSourceCode().trim().toUpperCase(Locale.ROOT));
        partner.setPartnerName(record.getSourceName().trim());
        partner.setNormalizedName(normalizedName);
        partner.setPartnerType(StringUtils.hasText(record.getPartnerType()) ? record.getPartnerType() : "COMPANY");
        partner.setCreditCode(incomingCode);
        partner.setDomicileType("DOMESTIC");
        partner.setStatus(1);
        partner.setVersion(0);
        partner.setDeleted(0);
        partnerMapper.insert(partner);
        return PartnerResolution.created(partner);
    }

    /** 为伙伴补录信用代码并推进版本。 */
    private void fillCreditCode(Long tenantId, MdPartner partner, String creditCode) {
        partnerMapper.update(null, new LambdaUpdateWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partner.getId())
                .set(MdPartner::getCreditCode, creditCode)
                .set(MdPartner::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        partner.setCreditCode(creditCode);
    }

    /** 停用伙伴角色；角色不存在或已停用时返{@code false}。 */
    private boolean disableRole(Long tenantId, Long partnerId, String role) {
        String normalized = role.trim().toUpperCase(Locale.ROOT);
        MdPartnerRole existing = partnerRoleMapper.selectOne(new LambdaQueryWrapper<MdPartnerRole>()
                .eq(MdPartnerRole::getTenantId, tenantId)
                .eq(MdPartnerRole::getPartnerId, partnerId)
                .eq(MdPartnerRole::getRoleCode, normalized)
                .last("LIMIT 1"));
        if (existing == null || (existing.getStatus() != null && existing.getStatus() == 0)) {
            return false;
        }
        partnerRoleMapper.update(null, new LambdaUpdateWrapper<MdPartnerRole>()
                .eq(MdPartnerRole::getTenantId, tenantId).eq(MdPartnerRole::getId, existing.getId())
                .set(MdPartnerRole::getStatus, 0)
                .set(MdPartnerRole::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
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

    /** 按规范化信用代码查询候选伙伴（与生成列守卫一致：去空白转大写）。 */
    private List<MdPartner> findPartnersByCreditCode(Long tenantId, String creditCode) {
        return partnerMapper.selectList(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .apply("UPPER(TRIM(credit_code)) = {0}", creditCode));
    }

    /** 按归一化名称查询候选伙伴。 */
    private List<MdPartner> findPartnersByNormalizedName(Long tenantId, String normalizedName) {
        return partnerMapper.selectList(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(MdPartner::getNormalizedName, normalizedName));
    }

    /** 上游是否已删除或进入终止/暂停/拉黑状态。 */
    private boolean isUpstreamInactive(MasterRequests.SourceRecord record) {
        if (record.getDeleted() != null && record.getDeleted() == 1) {
            return true;
        }
        String status = normalizeStatus(record.getStatus());
        return status != null && Set.of("BLACKLISTED", "ELIMINATED", "DELETED", "SUSPENDED").contains(status);
    }

    /** 规范化上游状态。 */
    private String normalizeStatus(String status) {
        return StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null;
    }

    /** 规范化统一社会信用代码：去除全部空白并转大写。 */
    private String normalizeCreditCode(String creditCode) {
        if (!StringUtils.hasText(creditCode)) {
            return null;
        }
        return creditCode.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    /** 伙伴归并结果：命中伙伴、是否新建、复核原因与候选快照。 */
    private record PartnerResolution(MdPartner partner, boolean created, String reviewReason,
                                     List<MdPartner> candidates) {

        static PartnerResolution reviewed(String reason, List<MdPartner> candidates) {
            return new PartnerResolution(null, false, reason, candidates);
        }

        static PartnerResolution resolved(MdPartner partner) {
            return new PartnerResolution(partner, false, null, List.of());
        }

        static PartnerResolution created(MdPartner partner) {
            return new PartnerResolution(partner, true, null, List.of());
        }
    }

    private void insertConversion(Long tenantId, Long skuId, String from, String to, java.math.BigDecimal factor) {
        MdUnitConversion conversion = new MdUnitConversion();
        conversion.setTenantId(tenantId);
        conversion.setSkuId(skuId);
        conversion.setFromUnit(from);
        conversion.setToUnit(to);
        conversion.setFactor(factor);
        conversion.setStatus(1);
        conversion.setVersion(0);
        conversion.setDeleted(0);
        conversionMapper.insert(conversion);
    }

    private boolean ensureRole(Long tenantId, Long partnerId, String role) {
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

    private void validateSource(MasterRequests.SourceRecord record) {
        String expectedDomain = switch (record.getSourceType()) {
            case "MATERIAL" -> "PROCUREMENT";
            case "CUSTOMER" -> "CRM";
            case "SUPPLIER" -> "SRM";
            default -> throw new BusinessException(400, "不支持的来源类型");
        };
        if (!expectedDomain.equals(record.getSourceDomain())) {
            throw new BusinessException(400, "来源域与来源类型不匹配: "
                    + record.getSourceDomain() + "/" + record.getSourceType());
        }
    }

    private String targetType(String sourceType) {
        return "MATERIAL".equals(sourceType) ? "SKU" : "PARTNER";
    }

    private String roleOf(MasterRequests.SourceRecord record) {
        if (StringUtils.hasText(record.getRoleCode())) {
            return record.getRoleCode();
        }
        return "CUSTOMER".equals(record.getSourceType()) ? "CUSTOMER" : "SUPPLIER";
    }

    private MdSourceMapping findMapping(Long tenantId, MasterRequests.SourceRecord record) {
        return findMapping(tenantId, record.getSourceDomain(), record.getSourceType(), record.getSourceId());
    }

    private MdSourceMapping findMapping(Long tenantId, String domain, String type, String sourceId) {
        return sourceMappingMapper.selectOne(new LambdaQueryWrapper<MdSourceMapping>()
                .eq(MdSourceMapping::getTenantId, tenantId)
                .eq(MdSourceMapping::getSourceDomain, domain)
                .eq(MdSourceMapping::getSourceType, type)
                .eq(MdSourceMapping::getSourceId, sourceId)
                .last("LIMIT 1"));
    }

    private void insertMapping(Long tenantId, MasterRequests.SourceRecord record, String targetType, Long targetId) {
        MdSourceMapping mapping = new MdSourceMapping();
        mapping.setTenantId(tenantId);
        mapping.setSourceDomain(record.getSourceDomain());
        mapping.setSourceType(record.getSourceType());
        mapping.setSourceId(record.getSourceId());
        mapping.setTargetType(targetType);
        mapping.setTargetId(targetId);
        mapping.setStatus("ACTIVE");
        mapping.setVersion(0);
        mapping.setDeleted(0);
        sourceMappingMapper.insert(mapping);
    }

    private void recordReview(Long tenantId, MasterRequests.SourceRecord record,
                              List<MdPartner> candidates, String reason) {
        List<Map<String, Object>> candidateList = candidates.stream()
                .map(partner -> Map.<String, Object>of(
                        "id", partner.getId(),
                        "partnerCode", partner.getPartnerCode(),
                        "partnerName", partner.getPartnerName()))
                .toList();
        String candidateJson;
        try {
            candidateJson = objectMapper.writeValueAsString(candidateList);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(500, "候选快照序列化失败");
        }
        MdMatchReview existing = matchReviewMapper.selectOne(new LambdaQueryWrapper<MdMatchReview>()
                .eq(MdMatchReview::getTenantId, tenantId)
                .eq(MdMatchReview::getSourceDomain, record.getSourceDomain())
                .eq(MdMatchReview::getSourceType, record.getSourceType())
                .eq(MdMatchReview::getSourceId, record.getSourceId())
                .last("LIMIT 1"));
        if (existing == null) {
            MdMatchReview review = new MdMatchReview();
            review.setTenantId(tenantId);
            review.setSourceDomain(record.getSourceDomain());
            review.setSourceType(record.getSourceType());
            review.setSourceId(record.getSourceId());
            review.setSourceName(record.getSourceName());
            review.setCandidateJson(candidateJson);
            review.setReason(reason);
            review.setStatus("PENDING");
            review.setVersion(0);
            review.setDeleted(0);
            matchReviewMapper.insert(review);
            return;
        }
        matchReviewMapper.update(null, new LambdaUpdateWrapper<MdMatchReview>()
                .eq(MdMatchReview::getId, existing.getId())
                .set(MdMatchReview::getSourceName, record.getSourceName())
                .set(MdMatchReview::getCandidateJson, candidateJson)
                .set(MdMatchReview::getReason, reason)
                .set(MdMatchReview::getStatus, "PENDING")
                .set(MdMatchReview::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
    }

    private MasterViews.ImportItemVO item(MasterRequests.SourceRecord record, String action,
                                          String targetType, Long targetId) {
        return MasterViews.ImportItemVO.builder()
                .sourceDomain(record.getSourceDomain())
                .sourceType(record.getSourceType())
                .sourceId(record.getSourceId())
                .action(action)
                .targetType(targetType)
                .targetId(targetId)
                .build();
    }

    private MdSku requireSku(Long tenantId, Long id) {
        MdSku sku = skuMapper.selectOne(new LambdaQueryWrapper<MdSku>()
                .eq(MdSku::getTenantId, tenantId).eq(MdSku::getId, id).last("LIMIT 1"));
        if (sku == null) {
            throw new BusinessException(404, "SKU 不存在");
        }
        return sku;
    }

    private MdPartner requirePartner(Long tenantId, Long id) {
        MdPartner partner = findPartner(tenantId, id);
        if (partner == null) {
            throw new BusinessException(404, "伙伴不存在");
        }
        return partner;
    }

    private MdPartner findPartner(Long tenantId, Long id) {
        return partnerMapper.selectOne(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, id).last("LIMIT 1"));
    }

    private MdSku findSkuByCode(Long tenantId, String code) {
        return skuMapper.selectOne(new LambdaQueryWrapper<MdSku>()
                .eq(MdSku::getTenantId, tenantId)
                .eq(MdSku::getSkuCode, code.trim().toUpperCase(Locale.ROOT))
                .last("LIMIT 1"));
    }

    private MdPartner findPartnerByCode(Long tenantId, String code) {
        return partnerMapper.selectOne(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId)
                .eq(MdPartner::getPartnerCode, code.trim().toUpperCase(Locale.ROOT))
                .last("LIMIT 1"));
    }

    private String normalize(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private <T> T runAsInternalTenant(Long tenantId, Supplier<T> supplier) {
        return com.omni.master.security.MasterSystemScope.runAsSystem(tenantId, supplier);
    }

    private MasterViews.SkuVO toSkuVO(MdSku sku) {
        List<MasterViews.UnitConversionVO> conversions = conversionMapper.selectList(
                        new LambdaQueryWrapper<MdUnitConversion>()
                                .eq(MdUnitConversion::getTenantId, sku.getTenantId())
                                .eq(MdUnitConversion::getSkuId, sku.getId())
                                .eq(MdUnitConversion::getStatus, 1)
                                .orderByAsc(MdUnitConversion::getId))
                .stream().map(conversion -> MasterViews.UnitConversionVO.builder()
                        .id(conversion.getId())
                        .fromUnit(conversion.getFromUnit())
                        .toUnit(conversion.getToUnit())
                        .factor(conversion.getFactor())
                        .build())
                .toList();
        return MasterViews.SkuVO.builder()
                .id(sku.getId())
                .skuCode(sku.getSkuCode())
                .skuName(sku.getSkuName())
                .baseUnit(sku.getBaseUnit())
                .categoryCode(sku.getCategoryCode())
                .status(sku.getStatus())
                .version(sku.getVersion())
                .conversions(conversions)
                .build();
    }

    private MasterViews.SourceMappingVO toMappingVO(MdSourceMapping mapping) {
        return MasterViews.SourceMappingVO.builder()
                .id(mapping.getId())
                .sourceDomain(mapping.getSourceDomain())
                .sourceType(mapping.getSourceType())
                .sourceId(mapping.getSourceId())
                .targetType(mapping.getTargetType())
                .targetId(mapping.getTargetId())
                .status(mapping.getStatus())
                .build();
    }

    private MasterViews.MatchReviewVO toReviewVO(MdMatchReview review) {
        return MasterViews.MatchReviewVO.builder()
                .id(review.getId())
                .sourceDomain(review.getSourceDomain())
                .sourceType(review.getSourceType())
                .sourceId(review.getSourceId())
                .sourceName(review.getSourceName())
                .candidateJson(review.getCandidateJson())
                .reason(review.getReason())
                .status(review.getStatus())
                .build();
    }
}
