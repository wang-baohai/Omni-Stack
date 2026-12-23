package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.mapper.MdLegalEntityMapper;
import com.omni.master.mapper.MdPartnerLegalEntityMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.service.PartnerLegalEntityService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 客商×我方法人×角色核算绑定服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PartnerLegalEntityServiceImpl implements PartnerLegalEntityService {

    private final MdPartnerLegalEntityMapper legalEntityBindingMapper;
    private final MdPartnerMapper partnerMapper;
    private final MdLegalEntityMapper legalEntityMapper;

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerLegalEntityVO> listByPartner(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        return legalEntityBindingMapper.selectList(new LambdaQueryWrapper<MdPartnerLegalEntity>()
                        .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                        .eq(MdPartnerLegalEntity::getPartnerId, partnerId)
                        .orderByAsc(MdPartnerLegalEntity::getLegalEntityCode)
                        .orderByAsc(MdPartnerLegalEntity::getRoleCode))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerLegalEntityVO bind(Long partnerId, MasterRequests.PartnerLegalEntityBindRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdLegalEntity legalEntity = legalEntityMapper.selectOne(new LambdaQueryWrapper<MdLegalEntity>()
                .eq(MdLegalEntity::getTenantId, tenantId)
                .eq(MdLegalEntity::getEntityCode, request.getLegalEntityCode().trim().toUpperCase(Locale.ROOT))
                .eq(MdLegalEntity::getStatus, 1)
                .last("LIMIT 1"));
        if (legalEntity == null) {
            throw new BusinessException(404, "我方法人不存在或已停用: " + request.getLegalEntityCode());
        }
        MdPartnerLegalEntity existing = legalEntityBindingMapper.selectOne(new LambdaQueryWrapper<MdPartnerLegalEntity>()
                .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                .eq(MdPartnerLegalEntity::getPartnerId, partnerId)
                .eq(MdPartnerLegalEntity::getLegalEntityId, legalEntity.getId())
                .eq(MdPartnerLegalEntity::getRoleCode, request.getRoleCode())
                .last("LIMIT 1"));
        if (existing != null) {
            throw new BusinessException(409, "该客商在该法人下已存在角色绑定");
        }
        MdPartnerLegalEntity binding = new MdPartnerLegalEntity();
        binding.setTenantId(tenantId);
        binding.setPartnerId(partnerId);
        binding.setLegalEntityId(legalEntity.getId());
        binding.setLegalEntityCode(legalEntity.getEntityCode());
        binding.setRoleCode(request.getRoleCode());
        binding.setCooperationStatus("ACTIVE");
        binding.setSettlementMode(StringUtils.hasText(request.getSettlementMode()) ? request.getSettlementMode() : "CREDIT");
        binding.setPaymentTermCode(request.getPaymentTermCode());
        binding.setDefaultCurrency(StringUtils.hasText(request.getDefaultCurrency())
                ? request.getDefaultCurrency().toUpperCase(Locale.ROOT) : legalEntity.getBaseCurrency());
        binding.setKeyAccountCode(request.getKeyAccountCode());
        binding.setFinanceAccountCode(request.getFinanceAccountCode());
        binding.setOwnerUserId(request.getOwnerUserId());
        binding.setOwnerUnitId(request.getOwnerUnitId());
        binding.setCreditPoolMode(StringUtils.hasText(request.getCreditPoolMode())
                ? request.getCreditPoolMode() : "ENTITY_SINGLE");
        binding.setVersion(0);
        binding.setDeleted(0);
        legalEntityBindingMapper.insert(binding);
        return toVO(binding);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerLegalEntityVO update(Long partnerId, Long bindingId,
                                                   MasterRequests.PartnerLegalEntityUpdateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerLegalEntity current = requireBinding(tenantId, partnerId, bindingId);
        if (!current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "法人绑定已被修改，请刷新后重试");
        }
        LambdaUpdateWrapper<MdPartnerLegalEntity> update = new LambdaUpdateWrapper<MdPartnerLegalEntity>()
                .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                .eq(MdPartnerLegalEntity::getId, bindingId)
                .eq(MdPartnerLegalEntity::getVersion, request.getVersion())
                .set(MdPartnerLegalEntity::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1");
        if (StringUtils.hasText(request.getCooperationStatus())) {
            update.set(MdPartnerLegalEntity::getCooperationStatus, request.getCooperationStatus());
        }
        if (StringUtils.hasText(request.getSettlementMode())) {
            update.set(MdPartnerLegalEntity::getSettlementMode, request.getSettlementMode());
        }
        if (request.getPaymentTermCode() != null) {
            update.set(MdPartnerLegalEntity::getPaymentTermCode, request.getPaymentTermCode());
        }
        if (StringUtils.hasText(request.getDefaultCurrency())) {
            update.set(MdPartnerLegalEntity::getDefaultCurrency, request.getDefaultCurrency().toUpperCase(Locale.ROOT));
        }
        if (request.getKeyAccountCode() != null) {
            update.set(MdPartnerLegalEntity::getKeyAccountCode, request.getKeyAccountCode());
        }
        if (request.getFinanceAccountCode() != null) {
            update.set(MdPartnerLegalEntity::getFinanceAccountCode, request.getFinanceAccountCode());
        }
        if (request.getOwnerUserId() != null) {
            update.set(MdPartnerLegalEntity::getOwnerUserId, request.getOwnerUserId());
        }
        if (request.getOwnerUnitId() != null) {
            update.set(MdPartnerLegalEntity::getOwnerUnitId, request.getOwnerUnitId());
        }
        if (StringUtils.hasText(request.getCreditPoolMode())) {
            update.set(MdPartnerLegalEntity::getCreditPoolMode, request.getCreditPoolMode());
        }
        if (legalEntityBindingMapper.update(null, update) != 1) {
            throw new BusinessException(409, "法人绑定已被修改，请刷新后重试");
        }
        return toVO(requireBinding(tenantId, partnerId, bindingId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerLegalEntityVO changeCooperationStatus(
            Long partnerId, Long bindingId, Integer version, String cooperationStatus) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerLegalEntity current = requireBinding(tenantId, partnerId, bindingId);
        if (version == null || !current.getVersion().equals(version)) {
            throw new BusinessException(409, "法人绑定已被修改，请刷新后重试");
        }
        int updated = legalEntityBindingMapper.update(null, new LambdaUpdateWrapper<MdPartnerLegalEntity>()
                .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                .eq(MdPartnerLegalEntity::getId, bindingId)
                .eq(MdPartnerLegalEntity::getVersion, version)
                .set(MdPartnerLegalEntity::getCooperationStatus, cooperationStatus)
                .set(MdPartnerLegalEntity::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "法人绑定已被修改，请刷新后重试");
        }
        return toVO(requireBinding(tenantId, partnerId, bindingId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MdPartnerLegalEntity ensureBinding(Long tenantId, Long partnerId, MdLegalEntity legalEntity,
                                              String roleCode, String settlementMode) {
        MdPartnerLegalEntity existing = legalEntityBindingMapper.selectOne(new LambdaQueryWrapper<MdPartnerLegalEntity>()
                .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                .eq(MdPartnerLegalEntity::getPartnerId, partnerId)
                .eq(MdPartnerLegalEntity::getLegalEntityId, legalEntity.getId())
                .eq(MdPartnerLegalEntity::getRoleCode, roleCode)
                .last("LIMIT 1"));
        if (existing != null) {
            if (!settlementMode.equals(existing.getSettlementMode())) {
                legalEntityBindingMapper.update(null, new LambdaUpdateWrapper<MdPartnerLegalEntity>()
                        .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                        .eq(MdPartnerLegalEntity::getId, existing.getId())
                        .set(MdPartnerLegalEntity::getSettlementMode, settlementMode)
                        .set(MdPartnerLegalEntity::getUpdateTime, LocalDateTime.now())
                        .setSql("version = version + 1"));
                existing.setSettlementMode(settlementMode);
            }
            return existing;
        }
        MdPartnerLegalEntity binding = new MdPartnerLegalEntity();
        binding.setTenantId(tenantId);
        binding.setPartnerId(partnerId);
        binding.setLegalEntityId(legalEntity.getId());
        binding.setLegalEntityCode(legalEntity.getEntityCode());
        binding.setRoleCode(roleCode);
        binding.setCooperationStatus("ACTIVE");
        binding.setSettlementMode(settlementMode);
        binding.setDefaultCurrency(legalEntity.getBaseCurrency());
        binding.setCreditPoolMode("ENTITY_SINGLE");
        binding.setVersion(0);
        binding.setDeleted(0);
        legalEntityBindingMapper.insert(binding);
        return binding;
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerLegalEntityVO findBinding(Long tenantId, Long partnerId,
                                                        String legalEntityCode, String roleCode) {
        MdPartnerLegalEntity binding = legalEntityBindingMapper.selectOne(new LambdaQueryWrapper<MdPartnerLegalEntity>()
                .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                .eq(MdPartnerLegalEntity::getPartnerId, partnerId)
                .eq(MdPartnerLegalEntity::getLegalEntityCode, legalEntityCode)
                .eq(MdPartnerLegalEntity::getRoleCode, roleCode)
                .last("LIMIT 1"));
        return binding == null ? null : toVO(binding);
    }

    private MdPartnerLegalEntity requireBinding(Long tenantId, Long partnerId, Long bindingId) {
        MdPartnerLegalEntity binding = legalEntityBindingMapper.selectOne(new LambdaQueryWrapper<MdPartnerLegalEntity>()
                .eq(MdPartnerLegalEntity::getTenantId, tenantId)
                .eq(MdPartnerLegalEntity::getPartnerId, partnerId)
                .eq(MdPartnerLegalEntity::getId, bindingId)
                .last("LIMIT 1"));
        if (binding == null) {
            throw new BusinessException(404, "法人绑定不存在");
        }
        return binding;
    }

    private void requirePartner(Long tenantId, Long partnerId) {
        Long count = partnerMapper.selectCount(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partnerId));
        if (count == null || count == 0) {
            throw new BusinessException(404, "伙伴不存在");
        }
    }

    private MasterViews.PartnerLegalEntityVO toVO(MdPartnerLegalEntity binding) {
        return MasterViews.PartnerLegalEntityVO.builder()
                .id(binding.getId())
                .partnerId(binding.getPartnerId())
                .legalEntityId(binding.getLegalEntityId())
                .legalEntityCode(binding.getLegalEntityCode())
                .roleCode(binding.getRoleCode())
                .cooperationStatus(binding.getCooperationStatus())
                .settlementMode(binding.getSettlementMode())
                .paymentTermCode(binding.getPaymentTermCode())
                .defaultCurrency(binding.getDefaultCurrency())
                .keyAccountCode(binding.getKeyAccountCode())
                .financeAccountCode(binding.getFinanceAccountCode())
                .ownerUserId(binding.getOwnerUserId())
                .ownerUnitId(binding.getOwnerUnitId())
                .creditPoolMode(binding.getCreditPoolMode())
                .version(binding.getVersion())
                .build();
    }
}
