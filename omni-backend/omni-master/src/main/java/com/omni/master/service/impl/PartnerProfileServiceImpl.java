package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerAddress;
import com.omni.master.entity.MdPartnerBankAccount;
import com.omni.master.entity.MdPartnerExtCode;
import com.omni.master.entity.MdPartnerQualification;
import com.omni.master.entity.MdPartnerTaxProfile;
import com.omni.master.mapper.MdPartnerAddressMapper;
import com.omni.master.mapper.MdPartnerBankAccountMapper;
import com.omni.master.mapper.MdPartnerExtCodeMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerQualificationMapper;
import com.omni.master.mapper.MdPartnerTaxProfileMapper;
import com.omni.master.security.MasterPiiMasker;
import com.omni.master.service.PartnerProfileService;
import com.omni.master.service.support.PartnerAuthorityGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 客商公共子资源服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PartnerProfileServiceImpl implements PartnerProfileService {

    private final MdPartnerMapper partnerMapper;
    private final MdPartnerAddressMapper addressMapper;
    private final MdPartnerTaxProfileMapper taxProfileMapper;
    private final MdPartnerBankAccountMapper bankAccountMapper;
    private final MdPartnerQualificationMapper qualificationMapper;
    private final MdPartnerExtCodeMapper extCodeMapper;

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerAddressVO> listAddresses(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        return addressMapper.selectList(new LambdaQueryWrapper<MdPartnerAddress>()
                        .eq(MdPartnerAddress::getTenantId, tenantId)
                        .eq(MdPartnerAddress::getPartnerId, partnerId)
                        .orderByDesc(MdPartnerAddress::getDefaultFlag)
                        .orderByAsc(MdPartnerAddress::getId))
                .stream().map(this::toAddressVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerAddressVO createAddress(Long partnerId, MasterRequests.PartnerAddressRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerAddress entity = new MdPartnerAddress();
        entity.setTenantId(tenantId);
        entity.setPartnerId(partnerId);
        entity.setAddressType(request.getAddressType());
        entity.setCountryCode(StringUtils.hasText(request.getCountryCode())
                ? request.getCountryCode().toUpperCase(Locale.ROOT) : "CN");
        entity.setProvince(request.getProvince());
        entity.setCity(request.getCity());
        entity.setDistrict(request.getDistrict());
        entity.setDetailAddress(request.getDetailAddress().trim());
        entity.setPostalCode(request.getPostalCode());
        entity.setDefaultFlag(request.getDefaultFlag() == null ? 0 : request.getDefaultFlag());
        entity.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        entity.setVersion(0);
        entity.setDeleted(0);
        if (entity.getDefaultFlag() == 1) {
            clearDefaultAddress(tenantId, partnerId, entity.getAddressType(), null);
        }
        addressMapper.insert(entity);
        return toAddressVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerAddressVO updateAddress(Long partnerId, Long id,
                                                      MasterRequests.PartnerAddressRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerAddress current = requireAddress(tenantId, partnerId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "地址已被修改，请刷新后重试");
        }
        int defaultFlag = request.getDefaultFlag() == null ? current.getDefaultFlag() : request.getDefaultFlag();
        if (defaultFlag == 1) {
            clearDefaultAddress(tenantId, partnerId, request.getAddressType(), id);
        }
        int updated = addressMapper.update(null, new LambdaUpdateWrapper<MdPartnerAddress>()
                .eq(MdPartnerAddress::getTenantId, tenantId)
                .eq(MdPartnerAddress::getId, id)
                .eq(MdPartnerAddress::getVersion, request.getVersion())
                .set(MdPartnerAddress::getAddressType, request.getAddressType())
                .set(MdPartnerAddress::getCountryCode, StringUtils.hasText(request.getCountryCode())
                        ? request.getCountryCode().toUpperCase(Locale.ROOT) : current.getCountryCode())
                .set(MdPartnerAddress::getProvince, request.getProvince())
                .set(MdPartnerAddress::getCity, request.getCity())
                .set(MdPartnerAddress::getDistrict, request.getDistrict())
                .set(MdPartnerAddress::getDetailAddress, request.getDetailAddress().trim())
                .set(MdPartnerAddress::getPostalCode, request.getPostalCode())
                .set(MdPartnerAddress::getDefaultFlag, defaultFlag)
                .set(MdPartnerAddress::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                .set(MdPartnerAddress::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "地址已被修改，请刷新后重试");
        }
        return toAddressVO(requireAddress(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerTaxProfileVO> listTaxProfiles(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        return taxProfileMapper.selectList(new LambdaQueryWrapper<MdPartnerTaxProfile>()
                        .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                        .eq(MdPartnerTaxProfile::getPartnerId, partnerId)
                        .orderByDesc(MdPartnerTaxProfile::getDefaultFlag)
                        .orderByAsc(MdPartnerTaxProfile::getId))
                .stream().map(this::toTaxProfileVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerTaxProfileVO createTaxProfile(Long partnerId, MasterRequests.PartnerTaxProfileRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerTaxProfile entity = new MdPartnerTaxProfile();
        entity.setTenantId(tenantId);
        entity.setPartnerId(partnerId);
        entity.setTaxNo(request.getTaxNo());
        entity.setInvoiceTitle(request.getInvoiceTitle().trim());
        entity.setTaxpayerType(StringUtils.hasText(request.getTaxpayerType()) ? request.getTaxpayerType() : "GENERAL");
        entity.setRegisteredAddress(request.getRegisteredAddress());
        entity.setRegisteredPhone(request.getRegisteredPhone());
        entity.setBankName(request.getBankName());
        entity.setBankAccountNo(request.getBankAccountNo());
        entity.setInvoiceEmail(request.getInvoiceEmail());
        entity.setDefaultFlag(request.getDefaultFlag() == null ? 0 : request.getDefaultFlag());
        entity.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        entity.setVersion(0);
        entity.setDeleted(0);
        if (entity.getDefaultFlag() == 1) {
            clearDefaultTaxProfile(tenantId, partnerId, null);
        }
        try {
            taxProfileMapper.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "税号或默认税务档案冲突");
        }
        return toTaxProfileVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerTaxProfileVO updateTaxProfile(Long partnerId, Long id,
                                                             MasterRequests.PartnerTaxProfileRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerTaxProfile current = requireTaxProfile(tenantId, partnerId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "税务档案已被修改，请刷新后重试");
        }
        String newTaxNo = request.getTaxNo();
        String newInvoiceTitle = request.getInvoiceTitle().trim();
        boolean taxIdentityChanged = !Objects.equals(current.getTaxNo(), newTaxNo)
                || !Objects.equals(current.getInvoiceTitle(), newInvoiceTitle);
        if (taxIdentityChanged
                && org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() != null) {
            PartnerAuthorityGuard.require("master:partner:tax-change",
                    "修改纳税人识别号或开票抬头需要 master:partner:tax-change 权限");
        }
        int defaultFlag = request.getDefaultFlag() == null ? current.getDefaultFlag() : request.getDefaultFlag();
        if (defaultFlag == 1) {
            clearDefaultTaxProfile(tenantId, partnerId, id);
        }
        try {
            int updated = taxProfileMapper.update(null, new LambdaUpdateWrapper<MdPartnerTaxProfile>()
                    .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                    .eq(MdPartnerTaxProfile::getId, id)
                    .eq(MdPartnerTaxProfile::getVersion, request.getVersion())
                    .set(MdPartnerTaxProfile::getTaxNo, newTaxNo)
                    .set(MdPartnerTaxProfile::getInvoiceTitle, newInvoiceTitle)
                    .set(MdPartnerTaxProfile::getTaxpayerType, StringUtils.hasText(request.getTaxpayerType())
                            ? request.getTaxpayerType() : current.getTaxpayerType())
                    .set(MdPartnerTaxProfile::getRegisteredAddress, request.getRegisteredAddress())
                    .set(MdPartnerTaxProfile::getRegisteredPhone, request.getRegisteredPhone())
                    .set(MdPartnerTaxProfile::getBankName, request.getBankName())
                    .set(MdPartnerTaxProfile::getBankAccountNo, request.getBankAccountNo())
                    .set(MdPartnerTaxProfile::getInvoiceEmail, request.getInvoiceEmail())
                    .set(MdPartnerTaxProfile::getDefaultFlag, defaultFlag)
                    .set(MdPartnerTaxProfile::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                    .set(MdPartnerTaxProfile::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "税务档案已被修改，请刷新后重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "税号或默认税务档案冲突");
        }
        return toTaxProfileVO(requireTaxProfile(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerBankAccountVO> listBankAccounts(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        return bankAccountMapper.selectList(new LambdaQueryWrapper<MdPartnerBankAccount>()
                        .eq(MdPartnerBankAccount::getTenantId, tenantId)
                        .eq(MdPartnerBankAccount::getPartnerId, partnerId)
                        .orderByDesc(MdPartnerBankAccount::getPrimaryFlag)
                        .orderByAsc(MdPartnerBankAccount::getId))
                .stream().map(this::toBankAccountVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerBankAccountVO createBankAccount(Long partnerId,
                                                              MasterRequests.PartnerBankAccountRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerBankAccount entity = new MdPartnerBankAccount();
        entity.setTenantId(tenantId);
        entity.setPartnerId(partnerId);
        entity.setAccountUsage(StringUtils.hasText(request.getAccountUsage()) ? request.getAccountUsage() : "BOTH");
        entity.setCurrencyCode(StringUtils.hasText(request.getCurrencyCode())
                ? request.getCurrencyCode().toUpperCase(Locale.ROOT) : "CNY");
        entity.setAccountName(request.getAccountName().trim());
        entity.setAccountNo(request.getAccountNo().trim());
        entity.setBankName(request.getBankName().trim());
        entity.setBankBranch(request.getBankBranch());
        entity.setBankCode(request.getBankCode());
        entity.setSwiftCode(request.getSwiftCode());
        entity.setPrimaryFlag(request.getPrimaryFlag() == null ? 0 : request.getPrimaryFlag());
        entity.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        entity.setVersion(0);
        entity.setDeleted(0);
        if (entity.getPrimaryFlag() == 1) {
            clearPrimaryBankAccount(tenantId, partnerId, entity.getAccountUsage(), null);
        }
        try {
            bankAccountMapper.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "银行账号已存在或主账号冲突");
        }
        return toBankAccountVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerBankAccountVO updateBankAccount(Long partnerId, Long id,
                                                              MasterRequests.PartnerBankAccountRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerBankAccount current = requireBankAccount(tenantId, partnerId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "银行账户已被修改，请刷新后重试");
        }
        String usage = StringUtils.hasText(request.getAccountUsage())
                ? request.getAccountUsage() : current.getAccountUsage();
        int primaryFlag = request.getPrimaryFlag() == null ? current.getPrimaryFlag() : request.getPrimaryFlag();
        if (primaryFlag == 1) {
            clearPrimaryBankAccount(tenantId, partnerId, usage, id);
        }
        try {
            int updated = bankAccountMapper.update(null, new LambdaUpdateWrapper<MdPartnerBankAccount>()
                    .eq(MdPartnerBankAccount::getTenantId, tenantId)
                    .eq(MdPartnerBankAccount::getId, id)
                    .eq(MdPartnerBankAccount::getVersion, request.getVersion())
                    .set(MdPartnerBankAccount::getAccountUsage, usage)
                    .set(MdPartnerBankAccount::getCurrencyCode, StringUtils.hasText(request.getCurrencyCode())
                            ? request.getCurrencyCode().toUpperCase(Locale.ROOT) : current.getCurrencyCode())
                    .set(MdPartnerBankAccount::getAccountName, request.getAccountName().trim())
                    .set(MdPartnerBankAccount::getAccountNo, request.getAccountNo().trim())
                    .set(MdPartnerBankAccount::getBankName, request.getBankName().trim())
                    .set(MdPartnerBankAccount::getBankBranch, request.getBankBranch())
                    .set(MdPartnerBankAccount::getBankCode, request.getBankCode())
                    .set(MdPartnerBankAccount::getSwiftCode, request.getSwiftCode())
                    .set(MdPartnerBankAccount::getPrimaryFlag, primaryFlag)
                    .set(MdPartnerBankAccount::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                    .set(MdPartnerBankAccount::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "银行账户已被修改，请刷新后重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "银行账号已存在或主账号冲突");
        }
        return toBankAccountVO(requireBankAccount(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerQualificationVO> listQualifications(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        return qualificationMapper.selectList(new LambdaQueryWrapper<MdPartnerQualification>()
                        .eq(MdPartnerQualification::getTenantId, tenantId)
                        .eq(MdPartnerQualification::getPartnerId, partnerId)
                        .orderByAsc(MdPartnerQualification::getExpiryDate)
                        .orderByAsc(MdPartnerQualification::getId))
                .stream().map(this::toQualificationVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerQualificationVO createQualification(
            Long partnerId, MasterRequests.PartnerQualificationRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerQualification entity = new MdPartnerQualification();
        entity.setTenantId(tenantId);
        entity.setPartnerId(partnerId);
        entity.setQualificationType(request.getQualificationType().trim());
        entity.setQualificationName(request.getQualificationName().trim());
        entity.setQualificationNo(request.getQualificationNo());
        entity.setIssuingAuthority(request.getIssuingAuthority());
        entity.setIssueDate(request.getIssueDate());
        entity.setExpiryDate(request.getExpiryDate());
        entity.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        entity.setVersion(0);
        entity.setDeleted(0);
        qualificationMapper.insert(entity);
        return toQualificationVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerQualificationVO updateQualification(
            Long partnerId, Long id, MasterRequests.PartnerQualificationRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerQualification current = requireQualification(tenantId, partnerId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "资质证照已被修改，请刷新后重试");
        }
        int updated = qualificationMapper.update(null, new LambdaUpdateWrapper<MdPartnerQualification>()
                .eq(MdPartnerQualification::getTenantId, tenantId)
                .eq(MdPartnerQualification::getId, id)
                .eq(MdPartnerQualification::getVersion, request.getVersion())
                .set(MdPartnerQualification::getQualificationType, request.getQualificationType().trim())
                .set(MdPartnerQualification::getQualificationName, request.getQualificationName().trim())
                .set(MdPartnerQualification::getQualificationNo, request.getQualificationNo())
                .set(MdPartnerQualification::getIssuingAuthority, request.getIssuingAuthority())
                .set(MdPartnerQualification::getIssueDate, request.getIssueDate())
                .set(MdPartnerQualification::getExpiryDate, request.getExpiryDate())
                .set(MdPartnerQualification::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                .set(MdPartnerQualification::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
        if (updated != 1) {
            throw new BusinessException(409, "资质证照已被修改，请刷新后重试");
        }
        return toQualificationVO(requireQualification(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    public List<MasterViews.PartnerExtCodeVO> listExtCodes(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        return extCodeMapper.selectList(new LambdaQueryWrapper<MdPartnerExtCode>()
                        .eq(MdPartnerExtCode::getTenantId, tenantId)
                        .eq(MdPartnerExtCode::getPartnerId, partnerId)
                        .orderByAsc(MdPartnerExtCode::getExtSystem)
                        .orderByAsc(MdPartnerExtCode::getId))
                .stream().map(this::toExtCodeVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerExtCodeVO createExtCode(Long partnerId, MasterRequests.PartnerExtCodeRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        long legalEntityId = request.getLegalEntityId() == null ? 0L : request.getLegalEntityId();
        Long duplicate = extCodeMapper.selectCount(new LambdaQueryWrapper<MdPartnerExtCode>()
                .eq(MdPartnerExtCode::getTenantId, tenantId)
                .eq(MdPartnerExtCode::getExtSystem, request.getExtSystem())
                .eq(MdPartnerExtCode::getLegalEntityId, legalEntityId)
                .eq(MdPartnerExtCode::getExtCode, request.getExtCode().trim()));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(409, "外部系统编码已存在");
        }
        MdPartnerExtCode entity = new MdPartnerExtCode();
        entity.setTenantId(tenantId);
        entity.setPartnerId(partnerId);
        entity.setLegalEntityId(legalEntityId);
        entity.setExtSystem(request.getExtSystem());
        entity.setExtCode(request.getExtCode().trim());
        entity.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        entity.setVersion(0);
        entity.setDeleted(0);
        try {
            extCodeMapper.insert(entity);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "外部系统编码已存在");
        }
        return toExtCodeVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerExtCodeVO updateExtCode(Long partnerId, Long id,
                                                      MasterRequests.PartnerExtCodeRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerExtCode current = requireExtCode(tenantId, partnerId, id);
        if (request.getVersion() == null || !current.getVersion().equals(request.getVersion())) {
            throw new BusinessException(409, "外部系统编码已被修改，请刷新后重试");
        }
        long legalEntityId = request.getLegalEntityId() == null ? current.getLegalEntityId() : request.getLegalEntityId();
        Long duplicate = extCodeMapper.selectCount(new LambdaQueryWrapper<MdPartnerExtCode>()
                .eq(MdPartnerExtCode::getTenantId, tenantId)
                .eq(MdPartnerExtCode::getExtSystem, request.getExtSystem())
                .eq(MdPartnerExtCode::getLegalEntityId, legalEntityId)
                .eq(MdPartnerExtCode::getExtCode, request.getExtCode().trim())
                .ne(MdPartnerExtCode::getId, id));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(409, "外部系统编码已存在");
        }
        try {
            int updated = extCodeMapper.update(null, new LambdaUpdateWrapper<MdPartnerExtCode>()
                    .eq(MdPartnerExtCode::getTenantId, tenantId)
                    .eq(MdPartnerExtCode::getId, id)
                    .eq(MdPartnerExtCode::getVersion, request.getVersion())
                    .set(MdPartnerExtCode::getLegalEntityId, legalEntityId)
                    .set(MdPartnerExtCode::getExtSystem, request.getExtSystem())
                    .set(MdPartnerExtCode::getExtCode, request.getExtCode().trim())
                    .set(MdPartnerExtCode::getStatus, request.getStatus() == null ? current.getStatus() : request.getStatus())
                    .set(MdPartnerExtCode::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "外部系统编码已被修改，请刷新后重试");
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "外部系统编码已存在");
        }
        return toExtCodeVO(requireExtCode(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerTaxProfileVO defaultTaxProfile(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerTaxProfile entity = taxProfileMapper.selectOne(new LambdaQueryWrapper<MdPartnerTaxProfile>()
                .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                .eq(MdPartnerTaxProfile::getPartnerId, partnerId)
                .eq(MdPartnerTaxProfile::getDefaultFlag, 1)
                .eq(MdPartnerTaxProfile::getStatus, 1)
                .orderByDesc(MdPartnerTaxProfile::getId)
                .last("LIMIT 1"));
        return entity == null ? null : toTaxProfileVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerBankAccountVO defaultBankAccount(Long partnerId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        MdPartnerBankAccount entity = bankAccountMapper.selectOne(new LambdaQueryWrapper<MdPartnerBankAccount>()
                .eq(MdPartnerBankAccount::getTenantId, tenantId)
                .eq(MdPartnerBankAccount::getPartnerId, partnerId)
                .eq(MdPartnerBankAccount::getPrimaryFlag, 1)
                .eq(MdPartnerBankAccount::getStatus, 1)
                .orderByDesc(MdPartnerBankAccount::getId)
                .last("LIMIT 1"));
        return entity == null ? null : toBankAccountVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerAddressVO setDefaultAddress(Long partnerId, Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerAddress current = requireAddress(tenantId, partnerId, id);
        if (!Integer.valueOf(1).equals(current.getDefaultFlag())) {
            clearDefaultAddress(tenantId, partnerId, current.getAddressType(), id);
            int updated = addressMapper.update(null, new LambdaUpdateWrapper<MdPartnerAddress>()
                    .eq(MdPartnerAddress::getTenantId, tenantId)
                    .eq(MdPartnerAddress::getId, id)
                    .eq(MdPartnerAddress::getVersion, current.getVersion())
                    .set(MdPartnerAddress::getDefaultFlag, 1)
                    .set(MdPartnerAddress::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "地址已被修改，请刷新后重试");
            }
        }
        return toAddressVO(requireAddress(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerTaxProfileVO setDefaultTaxProfile(Long partnerId, Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerTaxProfile current = requireTaxProfile(tenantId, partnerId, id);
        if (!Integer.valueOf(1).equals(current.getDefaultFlag())) {
            clearDefaultTaxProfile(tenantId, partnerId, id);
            int updated = taxProfileMapper.update(null, new LambdaUpdateWrapper<MdPartnerTaxProfile>()
                    .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                    .eq(MdPartnerTaxProfile::getId, id)
                    .eq(MdPartnerTaxProfile::getVersion, current.getVersion())
                    .set(MdPartnerTaxProfile::getDefaultFlag, 1)
                    .set(MdPartnerTaxProfile::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "税务档案已被修改，请刷新后重试");
            }
        }
        return toTaxProfileVO(requireTaxProfile(tenantId, partnerId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MasterViews.PartnerBankAccountVO setDefaultBankAccount(Long partnerId, Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requirePartner(tenantId, partnerId);
        MdPartnerBankAccount current = requireBankAccount(tenantId, partnerId, id);
        if (!Integer.valueOf(1).equals(current.getPrimaryFlag())) {
            clearPrimaryBankAccount(tenantId, partnerId, current.getAccountUsage(), id);
            int updated = bankAccountMapper.update(null, new LambdaUpdateWrapper<MdPartnerBankAccount>()
                    .eq(MdPartnerBankAccount::getTenantId, tenantId)
                    .eq(MdPartnerBankAccount::getId, id)
                    .eq(MdPartnerBankAccount::getVersion, current.getVersion())
                    .set(MdPartnerBankAccount::getPrimaryFlag, 1)
                    .set(MdPartnerBankAccount::getUpdateTime, LocalDateTime.now())
                    .setSql("version = version + 1"));
            if (updated != 1) {
                throw new BusinessException(409, "银行账户已被修改，请刷新后重试");
            }
        }
        return toBankAccountVO(requireBankAccount(tenantId, partnerId, id));
    }

    private void clearDefaultAddress(Long tenantId, Long partnerId, String addressType, Long excludeId) {
        addressMapper.update(null, new LambdaUpdateWrapper<MdPartnerAddress>()
                .eq(MdPartnerAddress::getTenantId, tenantId)
                .eq(MdPartnerAddress::getPartnerId, partnerId)
                .eq(MdPartnerAddress::getAddressType, addressType)
                .eq(MdPartnerAddress::getDefaultFlag, 1)
                .ne(excludeId != null, MdPartnerAddress::getId, excludeId)
                .set(MdPartnerAddress::getDefaultFlag, 0)
                .set(MdPartnerAddress::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
    }

    private void clearDefaultTaxProfile(Long tenantId, Long partnerId, Long excludeId) {
        taxProfileMapper.update(null, new LambdaUpdateWrapper<MdPartnerTaxProfile>()
                .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                .eq(MdPartnerTaxProfile::getPartnerId, partnerId)
                .eq(MdPartnerTaxProfile::getDefaultFlag, 1)
                .ne(excludeId != null, MdPartnerTaxProfile::getId, excludeId)
                .set(MdPartnerTaxProfile::getDefaultFlag, 0)
                .set(MdPartnerTaxProfile::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
    }

    private void clearPrimaryBankAccount(Long tenantId, Long partnerId, String accountUsage, Long excludeId) {
        bankAccountMapper.update(null, new LambdaUpdateWrapper<MdPartnerBankAccount>()
                .eq(MdPartnerBankAccount::getTenantId, tenantId)
                .eq(MdPartnerBankAccount::getPartnerId, partnerId)
                .eq(MdPartnerBankAccount::getAccountUsage, accountUsage)
                .eq(MdPartnerBankAccount::getPrimaryFlag, 1)
                .ne(excludeId != null, MdPartnerBankAccount::getId, excludeId)
                .set(MdPartnerBankAccount::getPrimaryFlag, 0)
                .set(MdPartnerBankAccount::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1"));
    }

    private void requirePartner(Long tenantId, Long partnerId) {
        Long count = partnerMapper.selectCount(new LambdaQueryWrapper<MdPartner>()
                .eq(MdPartner::getTenantId, tenantId).eq(MdPartner::getId, partnerId));
        if (count == null || count == 0) {
            throw new BusinessException(404, "伙伴不存在");
        }
    }

    private MdPartnerAddress requireAddress(Long tenantId, Long partnerId, Long id) {
        MdPartnerAddress entity = addressMapper.selectOne(new LambdaQueryWrapper<MdPartnerAddress>()
                .eq(MdPartnerAddress::getTenantId, tenantId)
                .eq(MdPartnerAddress::getPartnerId, partnerId)
                .eq(MdPartnerAddress::getId, id).last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(404, "地址不存在");
        }
        return entity;
    }

    private MdPartnerTaxProfile requireTaxProfile(Long tenantId, Long partnerId, Long id) {
        MdPartnerTaxProfile entity = taxProfileMapper.selectOne(new LambdaQueryWrapper<MdPartnerTaxProfile>()
                .eq(MdPartnerTaxProfile::getTenantId, tenantId)
                .eq(MdPartnerTaxProfile::getPartnerId, partnerId)
                .eq(MdPartnerTaxProfile::getId, id).last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(404, "税务档案不存在");
        }
        return entity;
    }

    private MdPartnerBankAccount requireBankAccount(Long tenantId, Long partnerId, Long id) {
        MdPartnerBankAccount entity = bankAccountMapper.selectOne(new LambdaQueryWrapper<MdPartnerBankAccount>()
                .eq(MdPartnerBankAccount::getTenantId, tenantId)
                .eq(MdPartnerBankAccount::getPartnerId, partnerId)
                .eq(MdPartnerBankAccount::getId, id).last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(404, "银行账户不存在");
        }
        return entity;
    }

    private MdPartnerQualification requireQualification(Long tenantId, Long partnerId, Long id) {
        MdPartnerQualification entity = qualificationMapper.selectOne(new LambdaQueryWrapper<MdPartnerQualification>()
                .eq(MdPartnerQualification::getTenantId, tenantId)
                .eq(MdPartnerQualification::getPartnerId, partnerId)
                .eq(MdPartnerQualification::getId, id).last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(404, "资质证照不存在");
        }
        return entity;
    }

    private MdPartnerExtCode requireExtCode(Long tenantId, Long partnerId, Long id) {
        MdPartnerExtCode entity = extCodeMapper.selectOne(new LambdaQueryWrapper<MdPartnerExtCode>()
                .eq(MdPartnerExtCode::getTenantId, tenantId)
                .eq(MdPartnerExtCode::getPartnerId, partnerId)
                .eq(MdPartnerExtCode::getId, id).last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(404, "外部系统编码不存在");
        }
        return entity;
    }

    private MasterViews.PartnerAddressVO toAddressVO(MdPartnerAddress entity) {
        return MasterViews.PartnerAddressVO.builder()
                .id(entity.getId()).partnerId(entity.getPartnerId())
                .addressType(entity.getAddressType()).countryCode(entity.getCountryCode())
                .province(entity.getProvince()).city(entity.getCity()).district(entity.getDistrict())
                .detailAddress(entity.getDetailAddress()).postalCode(entity.getPostalCode())
                .defaultFlag(entity.getDefaultFlag()).status(entity.getStatus()).version(entity.getVersion())
                .build();
    }

    private MasterViews.PartnerTaxProfileVO toTaxProfileVO(MdPartnerTaxProfile entity) {
        boolean canViewPii = MasterPiiMasker.canViewPii();
        return MasterViews.PartnerTaxProfileVO.builder()
                .id(entity.getId()).partnerId(entity.getPartnerId())
                .taxNo(canViewPii ? entity.getTaxNo() : MasterPiiMasker.maskTaxNo(entity.getTaxNo()))
                .invoiceTitle(entity.getInvoiceTitle())
                .taxpayerType(entity.getTaxpayerType()).registeredAddress(entity.getRegisteredAddress())
                .registeredPhone(canViewPii ? entity.getRegisteredPhone() : MasterPiiMasker.maskPhone(entity.getRegisteredPhone()))
                .bankName(entity.getBankName())
                .bankAccountNo(canViewPii ? entity.getBankAccountNo() : MasterPiiMasker.maskBankAccount(entity.getBankAccountNo()))
                .invoiceEmail(canViewPii ? entity.getInvoiceEmail() : MasterPiiMasker.maskEmail(entity.getInvoiceEmail()))
                .defaultFlag(entity.getDefaultFlag()).status(entity.getStatus()).version(entity.getVersion())
                .build();
    }

    private MasterViews.PartnerBankAccountVO toBankAccountVO(MdPartnerBankAccount entity) {
        boolean canViewPii = MasterPiiMasker.canViewPii();
        return MasterViews.PartnerBankAccountVO.builder()
                .id(entity.getId()).partnerId(entity.getPartnerId())
                .accountUsage(entity.getAccountUsage()).currencyCode(entity.getCurrencyCode())
                .accountName(entity.getAccountName())
                .accountNo(canViewPii ? entity.getAccountNo() : MasterPiiMasker.maskBankAccount(entity.getAccountNo()))
                .bankName(entity.getBankName()).bankBranch(entity.getBankBranch())
                .bankCode(entity.getBankCode()).swiftCode(entity.getSwiftCode())
                .primaryFlag(entity.getPrimaryFlag()).status(entity.getStatus()).version(entity.getVersion())
                .build();
    }

    private MasterViews.PartnerQualificationVO toQualificationVO(MdPartnerQualification entity) {
        return MasterViews.PartnerQualificationVO.builder()
                .id(entity.getId()).partnerId(entity.getPartnerId())
                .qualificationType(entity.getQualificationType()).qualificationName(entity.getQualificationName())
                .qualificationNo(entity.getQualificationNo()).issuingAuthority(entity.getIssuingAuthority())
                .issueDate(entity.getIssueDate()).expiryDate(entity.getExpiryDate())
                .status(entity.getStatus()).version(entity.getVersion())
                .build();
    }

    private MasterViews.PartnerExtCodeVO toExtCodeVO(MdPartnerExtCode entity) {
        return MasterViews.PartnerExtCodeVO.builder()
                .id(entity.getId()).partnerId(entity.getPartnerId())
                .legalEntityId(entity.getLegalEntityId()).extSystem(entity.getExtSystem())
                .extCode(entity.getExtCode()).status(entity.getStatus()).version(entity.getVersion())
                .build();
    }
}
