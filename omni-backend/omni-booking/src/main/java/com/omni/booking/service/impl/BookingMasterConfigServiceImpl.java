package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingSpaceEnhanceDtos;
import com.omni.booking.entity.BkgActypeUld;
import com.omni.booking.entity.BkgAirRouteControl;
import com.omni.booking.entity.BkgCfgUnit;
import com.omni.booking.entity.BkgCharterCompany;
import com.omni.booking.entity.BkgCharterCompanyUser;
import com.omni.booking.entity.BkgDataPermission;
import com.omni.booking.entity.BkgEmbargoAirport;
import com.omni.booking.entity.BkgLicenseAgreement;
import com.omni.booking.entity.BkgMarketingDept;
import com.omni.booking.entity.BkgMarketingOffice;
import com.omni.booking.entity.BkgParticipantVip;
import com.omni.booking.entity.BkgPreForeignFlight;
import com.omni.booking.entity.BkgSplGroup;
import com.omni.booking.entity.BkgUserSetting;
import com.omni.booking.mapper.BkgActypeUldMapper;
import com.omni.booking.mapper.BkgAirRouteControlMapper;
import com.omni.booking.mapper.BkgCfgUnitMapper;
import com.omni.booking.mapper.BkgCharterCompanyMapper;
import com.omni.booking.mapper.BkgCharterCompanyUserMapper;
import com.omni.booking.mapper.BkgDataPermissionMapper;
import com.omni.booking.mapper.BkgEmbargoAirportMapper;
import com.omni.booking.mapper.BkgLicenseAgreementMapper;
import com.omni.booking.mapper.BkgMarketingDeptMapper;
import com.omni.booking.mapper.BkgMarketingOfficeMapper;
import com.omni.booking.mapper.BkgParticipantVipMapper;
import com.omni.booking.mapper.BkgPreForeignFlightMapper;
import com.omni.booking.mapper.BkgSplGroupMapper;
import com.omni.booking.mapper.BkgUserSettingMapper;
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订舱扩展主数据与营销组织配置中心服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingMasterConfigServiceImpl implements BookingMasterConfigService {

    private final BkgActypeUldMapper actypeUldMapper;
    private final BkgAirRouteControlMapper routeControlMapper;
    private final BkgCharterCompanyMapper charterCompanyMapper;
    private final BkgCharterCompanyUserMapper charterCompanyUserMapper;
    private final BkgEmbargoAirportMapper embargoAirportMapper;
    private final BkgSplGroupMapper splGroupMapper;
    private final BkgLicenseAgreementMapper licenseAgreementMapper;
    private final BkgCfgUnitMapper cfgUnitMapper;
    private final BkgPreForeignFlightMapper preForeignFlightMapper;
    private final BkgMarketingDeptMapper marketingDeptMapper;
    private final BkgMarketingOfficeMapper marketingOfficeMapper;
    private final BkgDataPermissionMapper dataPermissionMapper;
    private final BkgUserSettingMapper userSettingMapper;
    private final BkgParticipantVipMapper participantVipMapper;

    // ==================== 机型板箱 ====================

    @Override
    public List<BkgActypeUld> listActypeUlds(String actype) {
        LambdaQueryWrapper<BkgActypeUld> w = new LambdaQueryWrapper<BkgActypeUld>()
                .orderByAsc(BkgActypeUld::getActype, BkgActypeUld::getDisplayOrder, BkgActypeUld::getUldType);
        if (StringUtils.hasText(actype)) {
            w.eq(BkgActypeUld::getActype, upper(actype));
        }
        return actypeUldMapper.selectList(w);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgActypeUld saveActypeUld(Long id, BookingSpaceEnhanceDtos.ActypeUldSaveRequest req) {
        BkgActypeUld entity = id != null ? requireFound(actypeUldMapper.selectById(id), "机型板箱配置不存在") : new BkgActypeUld();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setActype(upper(req.getActype()));
        entity.setUldType(upper(req.getUldType()));
        entity.setUldCategory(upper(req.getUldCategory()));
        entity.setIsReqAllowed(req.getIsReqAllowed() != null ? req.getIsReqAllowed() : 1);
        entity.setIsBlnAllowed(req.getIsBlnAllowed() != null ? req.getIsBlnAllowed() : 1);
        entity.setDisplayOrder(req.getDisplayOrder() != null ? req.getDisplayOrder() : 10);
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            actypeUldMapper.updateById(entity);
        } else {
            actypeUldMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteActypeUld(Long id) {
        requireFound(actypeUldMapper.selectById(id), "机型板箱配置不存在");
        actypeUldMapper.deleteById(id);
    }

    @Override
    public List<BkgActypeUld> resolveEffectiveActypeUlds(String actype) {
        if (StringUtils.hasText(actype)) {
            List<BkgActypeUld> specific = actypeUldMapper.selectList(new LambdaQueryWrapper<BkgActypeUld>()
                    .eq(BkgActypeUld::getActype, upper(actype))
                    .eq(BkgActypeUld::getStatus, "ENABLED")
                    .orderByAsc(BkgActypeUld::getDisplayOrder));
            if (!specific.isEmpty()) {
                return specific;
            }
        }
        return actypeUldMapper.selectList(new LambdaQueryWrapper<BkgActypeUld>()
                .eq(BkgActypeUld::getActype, "ALL")
                .eq(BkgActypeUld::getStatus, "ENABLED")
                .orderByAsc(BkgActypeUld::getDisplayOrder));
    }

    // ==================== 航线管辖 ====================

    @Override
    public List<BkgAirRouteControl> listAirRouteControls() {
        return routeControlMapper.selectList(new LambdaQueryWrapper<BkgAirRouteControl>()
                .orderByAsc(BkgAirRouteControl::getDepAirportCode, BkgAirRouteControl::getArrAirportCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgAirRouteControl saveAirRouteControl(Long id, BookingSpaceEnhanceDtos.AirRouteControlSaveRequest req) {
        BkgAirRouteControl entity = id != null ? requireFound(routeControlMapper.selectById(id), "航线管辖配置不存在") : new BkgAirRouteControl();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setDepAirportCode(upper(req.getDepAirportCode()));
        entity.setArrAirportCode(upper(req.getArrAirportCode()));
        entity.setControlCityCode(upper(req.getControlCityCode()));
        entity.setDi(upper(req.getDi()));
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            routeControlMapper.updateById(entity);
        } else {
            routeControlMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAirRouteControl(Long id) {
        requireFound(routeControlMapper.selectById(id), "航线管辖配置不存在");
        routeControlMapper.deleteById(id);
    }

    // ==================== 包舱公司与人员 ====================

    @Override
    public List<BkgCharterCompany> listCharterCompanies() {
        return charterCompanyMapper.selectList(new LambdaQueryWrapper<BkgCharterCompany>()
                .orderByAsc(BkgCharterCompany::getCompanyCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgCharterCompany saveCharterCompany(Long id, BookingSpaceEnhanceDtos.CharterCompanySaveRequest req) {
        BkgCharterCompany entity = id != null ? requireFound(charterCompanyMapper.selectById(id), "包舱公司不存在") : new BkgCharterCompany();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setCompanyCode(upper(req.getCompanyCode()));
        entity.setCompanyName(req.getCompanyName().trim());
        entity.setContactName(req.getContactName());
        entity.setContactPhone(req.getContactPhone());
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            charterCompanyMapper.updateById(entity);
        } else {
            charterCompanyMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCharterCompany(Long id) {
        requireFound(charterCompanyMapper.selectById(id), "包舱公司不存在");
        charterCompanyUserMapper.delete(new LambdaQueryWrapper<BkgCharterCompanyUser>()
                .eq(BkgCharterCompanyUser::getCompanyId, id));
        charterCompanyMapper.deleteById(id);
    }

    @Override
    public List<BkgCharterCompanyUser> listCharterCompanyUsers(Long companyId) {
        LambdaQueryWrapper<BkgCharterCompanyUser> w = new LambdaQueryWrapper<>();
        if (companyId != null) {
            w.eq(BkgCharterCompanyUser::getCompanyId, companyId);
        }
        return charterCompanyUserMapper.selectList(w);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgCharterCompanyUser bindCharterCompanyUser(BookingSpaceEnhanceDtos.CharterCompanyUserBindRequest req) {
        requireFound(charterCompanyMapper.selectById(req.getCompanyId()), "包舱公司不存在");
        BkgCharterCompanyUser existed = charterCompanyUserMapper.selectOne(new LambdaQueryWrapper<BkgCharterCompanyUser>()
                .eq(BkgCharterCompanyUser::getCompanyId, req.getCompanyId())
                .eq(BkgCharterCompanyUser::getUserId, req.getUserId())
                .last("LIMIT 1"));
        if (existed != null) {
            return existed;
        }
        BkgCharterCompanyUser entity = new BkgCharterCompanyUser();
        entity.setTenantId(ServiceIdentityContext.requireTenantId());
        entity.setCompanyId(req.getCompanyId());
        entity.setUserId(req.getUserId());
        entity.setUsername(req.getUsername());
        charterCompanyUserMapper.insert(entity);
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unbindCharterCompanyUser(Long id) {
        requireFound(charterCompanyUserMapper.selectById(id), "包舱公司人员关系不存在");
        charterCompanyUserMapper.deleteById(id);
    }

    // ==================== 航站级禁运 ====================

    @Override
    public List<BkgEmbargoAirport> listEmbargoAirports() {
        return embargoAirportMapper.selectList(new LambdaQueryWrapper<BkgEmbargoAirport>()
                .orderByAsc(BkgEmbargoAirport::getEmbargoAirportCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgEmbargoAirport saveEmbargoAirport(Long id, BookingSpaceEnhanceDtos.EmbargoAirportSaveRequest req) {
        BkgEmbargoAirport entity = id != null ? requireFound(embargoAirportMapper.selectById(id), "航站禁运规则不存在") : new BkgEmbargoAirport();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setEmbargoAirportCode(upper(req.getEmbargoAirportCode()));
        entity.setApplySplGroupCode(upperOrNull(req.getApplySplGroupCode()));
        entity.setApplySplCode(upperOrNull(req.getApplySplCode()));
        entity.setApplyCommodityCode(upperOrNull(req.getApplyCommodityCode()));
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setEmbargoMessage(req.getEmbargoMessage().trim());
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            embargoAirportMapper.updateById(entity);
        } else {
            embargoAirportMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteEmbargoAirport(Long id) {
        requireFound(embargoAirportMapper.selectById(id), "航站禁运规则不存在");
        embargoAirportMapper.deleteById(id);
    }

    // ==================== 特货分组 ====================

    @Override
    public List<BkgSplGroup> listSplGroups() {
        return splGroupMapper.selectList(new LambdaQueryWrapper<BkgSplGroup>()
                .orderByAsc(BkgSplGroup::getSort, BkgSplGroup::getGroupCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgSplGroup saveSplGroup(Long id, BookingSpaceEnhanceDtos.SplGroupSaveRequest req) {
        BkgSplGroup entity = id != null ? requireFound(splGroupMapper.selectById(id), "特货分组不存在") : new BkgSplGroup();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setGroupCode(upper(req.getGroupCode()));
        entity.setGroupName(req.getGroupName().trim());
        entity.setSplCodes(upper(req.getSplCodes()));
        entity.setSort(req.getSort() != null ? req.getSort() : 10);
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            splGroupMapper.updateById(entity);
        } else {
            splGroupMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSplGroup(Long id) {
        requireFound(splGroupMapper.selectById(id), "特货分组不存在");
        splGroupMapper.deleteById(id);
    }

    @Override
    public Set<String> expandSplGroupCodes(String groupCodesCsv) {
        Set<String> groupCodes = parseCsv(groupCodesCsv);
        if (groupCodes.isEmpty()) {
            return Set.of();
        }
        List<BkgSplGroup> groups = splGroupMapper.selectList(new LambdaQueryWrapper<BkgSplGroup>()
                .in(BkgSplGroup::getGroupCode, groupCodes)
                .eq(BkgSplGroup::getStatus, "ENABLED"));
        Set<String> result = new LinkedHashSet<>();
        for (BkgSplGroup g : groups) {
            result.addAll(parseCsv(g.getSplCodes()));
        }
        return result;
    }

    // ==================== BUP 协议授权 ====================

    @Override
    public List<BkgLicenseAgreement> listLicenseAgreements() {
        return licenseAgreementMapper.selectList(new LambdaQueryWrapper<BkgLicenseAgreement>()
                .orderByDesc(BkgLicenseAgreement::getCreateTime));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgLicenseAgreement saveLicenseAgreement(Long id, BookingSpaceEnhanceDtos.LicenseAgreementSaveRequest req) {
        BkgLicenseAgreement entity = id != null ? requireFound(licenseAgreementMapper.selectById(id), "BUP授权协议不存在") : new BkgLicenseAgreement();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setParticipantCode(upper(req.getParticipantCode()));
        entity.setAgreementCode(req.getAgreementCode().trim());
        entity.setCarrierCode(upper(req.getCarrierCode()));
        entity.setDepAirportCode(upperOrNull(req.getDepAirportCode()));
        entity.setArrAirportCode(upperOrNull(req.getArrAirportCode()));
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            licenseAgreementMapper.updateById(entity);
        } else {
            licenseAgreementMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteLicenseAgreement(Long id) {
        requireFound(licenseAgreementMapper.selectById(id), "BUP授权协议不存在");
        licenseAgreementMapper.deleteById(id);
    }

    @Override
    public boolean hasValidBupLicense(String participantCode, String carrierCode,
                                      String depAirportCode, String arrAirportCode, LocalDate flightDate) {
        if (!StringUtils.hasText(participantCode) || !StringUtils.hasText(carrierCode)) {
            return false;
        }
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        List<BkgLicenseAgreement> list = licenseAgreementMapper.selectList(new LambdaQueryWrapper<BkgLicenseAgreement>()
                .eq(BkgLicenseAgreement::getParticipantCode, upper(participantCode))
                .eq(BkgLicenseAgreement::getCarrierCode, upper(carrierCode))
                .eq(BkgLicenseAgreement::getStatus, "ENABLED")
                .le(BkgLicenseAgreement::getEffectiveDate, date)
                .and(w -> w.isNull(BkgLicenseAgreement::getExpireDate).or().ge(BkgLicenseAgreement::getExpireDate, date)));
        for (BkgLicenseAgreement a : list) {
            boolean depOk = !StringUtils.hasText(a.getDepAirportCode()) || a.getDepAirportCode().equalsIgnoreCase(depAirportCode);
            boolean arrOk = !StringUtils.hasText(a.getArrAirportCode()) || a.getArrAirportCode().equalsIgnoreCase(arrAirportCode);
            if (depOk && arrOk) {
                return true;
            }
        }
        return false;
    }

    // ==================== 国家计量单位 ====================

    @Override
    public List<BkgCfgUnit> listCfgUnits() {
        return cfgUnitMapper.selectList(new LambdaQueryWrapper<BkgCfgUnit>()
                .orderByAsc(BkgCfgUnit::getCountryCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgCfgUnit saveCfgUnit(Long id, BookingSpaceEnhanceDtos.CfgUnitSaveRequest req) {
        BkgCfgUnit entity = id != null ? requireFound(cfgUnitMapper.selectById(id), "国家计量单位不存在") : new BkgCfgUnit();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setCountryCode(upper(req.getCountryCode()));
        entity.setMeasUnit(upper(req.getMeasUnit()));
        entity.setVolUnit(upper(req.getVolUnit()));
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            cfgUnitMapper.updateById(entity);
        } else {
            cfgUnitMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCfgUnit(Long id) {
        requireFound(cfgUnitMapper.selectById(id), "国家计量单位不存在");
        cfgUnitMapper.deleteById(id);
    }

    // ==================== 外航预置白名单 ====================

    @Override
    public List<BkgPreForeignFlight> listForeignFlights() {
        return preForeignFlightMapper.selectList(new LambdaQueryWrapper<BkgPreForeignFlight>()
                .orderByAsc(BkgPreForeignFlight::getCarrierCode, BkgPreForeignFlight::getOrigin));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgPreForeignFlight saveForeignFlight(Long id, BookingSpaceEnhanceDtos.PreForeignFlightSaveRequest req) {
        BkgPreForeignFlight entity = id != null ? requireFound(preForeignFlightMapper.selectById(id), "外航预置记录不存在") : new BkgPreForeignFlight();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setCarrierCode(upper(req.getCarrierCode()));
        entity.setFlightNo(req.getFlightNo().trim().toUpperCase(Locale.ROOT));
        entity.setOrigin(upper(req.getOrigin()));
        entity.setDest(upper(req.getDest()));
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setExpireDate(req.getExpireDate());
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            preForeignFlightMapper.updateById(entity);
        } else {
            preForeignFlightMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteForeignFlight(Long id) {
        requireFound(preForeignFlightMapper.selectById(id), "外航预置记录不存在");
        preForeignFlightMapper.deleteById(id);
    }

    @Override
    public boolean isPreForeignFlightAllowed(String carrierCode, String flightNo, String origin, String dest, LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now();
        List<BkgPreForeignFlight> list = preForeignFlightMapper.selectList(new LambdaQueryWrapper<BkgPreForeignFlight>()
                .eq(BkgPreForeignFlight::getCarrierCode, upper(carrierCode))
                .eq(BkgPreForeignFlight::getOrigin, upper(origin))
                .eq(BkgPreForeignFlight::getDest, upper(dest))
                .eq(BkgPreForeignFlight::getStatus, "ENABLED")
                .le(BkgPreForeignFlight::getEffectiveDate, target)
                .and(w -> w.isNull(BkgPreForeignFlight::getExpireDate).or().ge(BkgPreForeignFlight::getExpireDate, target)));
        for (BkgPreForeignFlight f : list) {
            if ("***".equals(f.getFlightNo()) || f.getFlightNo().equalsIgnoreCase(flightNo)) {
                return true;
            }
        }
        return false;
    }

    // ==================== 营销大区/营业点/权限/用户绑定 ====================

    @Override
    public List<BkgMarketingDept> listMarketingDepts() {
        return marketingDeptMapper.selectList(new LambdaQueryWrapper<BkgMarketingDept>()
                .orderByAsc(BkgMarketingDept::getDeptCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgMarketingDept saveMarketingDept(Long id, BookingSpaceEnhanceDtos.MarketingDeptSaveRequest req) {
        BkgMarketingDept entity = id != null ? requireFound(marketingDeptMapper.selectById(id), "营销大区不存在") : new BkgMarketingDept();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setDeptCode(upper(req.getDeptCode()));
        entity.setDeptName(req.getDeptName().trim());
        entity.setRegionType(upper(req.getRegionType()));
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            marketingDeptMapper.updateById(entity);
        } else {
            marketingDeptMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMarketingDept(Long id) {
        requireFound(marketingDeptMapper.selectById(id), "营销大区不存在");
        marketingDeptMapper.deleteById(id);
    }

    @Override
    public List<BkgMarketingOffice> listMarketingOffices(Long deptId) {
        LambdaQueryWrapper<BkgMarketingOffice> w = new LambdaQueryWrapper<BkgMarketingOffice>()
                .orderByAsc(BkgMarketingOffice::getOfficeCode);
        if (deptId != null) {
            w.eq(BkgMarketingOffice::getDeptId, deptId);
        }
        return marketingOfficeMapper.selectList(w);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgMarketingOffice saveMarketingOffice(Long id, BookingSpaceEnhanceDtos.MarketingOfficeSaveRequest req) {
        BkgMarketingOffice entity = id != null ? requireFound(marketingOfficeMapper.selectById(id), "营销营业点不存在") : new BkgMarketingOffice();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setDeptId(req.getDeptId());
        entity.setOfficeCode(upper(req.getOfficeCode()));
        entity.setOfficeName(req.getOfficeName().trim());
        entity.setCityCode(upper(req.getCityCode()));
        entity.setAdminCities(upperOrNull(req.getAdminCities()));
        entity.setDi(upper(req.getDi()));
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            marketingOfficeMapper.updateById(entity);
        } else {
            marketingOfficeMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMarketingOffice(Long id) {
        requireFound(marketingOfficeMapper.selectById(id), "营销营业点不存在");
        marketingOfficeMapper.deleteById(id);
    }

    @Override
    public List<BkgDataPermission> listDataPermissions() {
        return dataPermissionMapper.selectList(new LambdaQueryWrapper<BkgDataPermission>()
                .orderByAsc(BkgDataPermission::getId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgDataPermission saveDataPermission(Long id, BookingSpaceEnhanceDtos.DataPermissionSaveRequest req) {
        BkgDataPermission entity = id != null ? requireFound(dataPermissionMapper.selectById(id), "数据权限模板不存在") : new BkgDataPermission();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setPermissionName(req.getPermissionName().trim());
        entity.setScopeType(upper(req.getScopeType()));
        entity.setApplyDi(upper(req.getApplyDi()));
        entity.setCustomizedDepts(upperOrNull(req.getCustomizedDepts()));
        entity.setCustomizedOffices(upperOrNull(req.getCustomizedOffices()));
        entity.setCustomizedCities(upperOrNull(req.getCustomizedCities()));
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            dataPermissionMapper.updateById(entity);
        } else {
            dataPermissionMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDataPermission(Long id) {
        requireFound(dataPermissionMapper.selectById(id), "数据权限模板不存在");
        dataPermissionMapper.deleteById(id);
    }

    @Override
    public List<BkgUserSetting> listUserSettings() {
        return userSettingMapper.selectList(new LambdaQueryWrapper<BkgUserSetting>()
                .orderByAsc(BkgUserSetting::getUserId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgUserSetting saveUserSetting(Long id, BookingSpaceEnhanceDtos.UserSettingSaveRequest req) {
        BkgUserSetting entity;
        if (id != null) {
            entity = requireFound(userSettingMapper.selectById(id), "用户营销配置不存在");
        } else {
            entity = userSettingMapper.selectOne(new LambdaQueryWrapper<BkgUserSetting>()
                    .eq(BkgUserSetting::getUserId, req.getUserId())
                    .last("LIMIT 1"));
            if (entity == null) {
                entity = new BkgUserSetting();
                entity.setTenantId(ServiceIdentityContext.requireTenantId());
            }
        }
        entity.setUserId(req.getUserId());
        entity.setUsername(req.getUsername());
        entity.setMarketingOfficeId(req.getMarketingOfficeId());
        entity.setDataPermissionId(req.getDataPermissionId());
        entity.setDomainCode(StringUtils.hasText(req.getDomainCode()) ? upper(req.getDomainCode()) : "IMI");
        entity.setStatus(defaultStatus(req.getStatus()));
        if (entity.getId() != null) {
            userSettingMapper.updateById(entity);
        } else {
            userSettingMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUserSetting(Long id) {
        requireFound(userSettingMapper.selectById(id), "用户营销配置不存在");
        userSettingMapper.deleteById(id);
    }

    // ==================== 代理人-VIP 大客户授权 ====================

    @Override
    public List<BkgParticipantVip> listParticipantVips() {
        return participantVipMapper.selectList(new LambdaQueryWrapper<BkgParticipantVip>()
                .orderByAsc(BkgParticipantVip::getAgentCode, BkgParticipantVip::getVipCode));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BkgParticipantVip saveParticipantVip(Long id, BookingSpaceEnhanceDtos.ParticipantVipSaveRequest req) {
        BkgParticipantVip entity = id != null ? requireFound(participantVipMapper.selectById(id), "VIP授权关系不存在") : new BkgParticipantVip();
        if (id == null) {
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAgentCode(upper(req.getAgentCode()));
        entity.setVipCode(upper(req.getVipCode()));
        entity.setVipName(req.getVipName());
        entity.setDi(upper(req.getDi()));
        entity.setCityCode(upperOrNull(req.getCityCode()));
        entity.setStatus(defaultStatus(req.getStatus()));
        if (id != null) {
            participantVipMapper.updateById(entity);
        } else {
            participantVipMapper.insert(entity);
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteParticipantVip(Long id) {
        requireFound(participantVipMapper.selectById(id), "VIP授权关系不存在");
        participantVipMapper.deleteById(id);
    }

    @Override
    public boolean isVipAuthorized(String agentCode, String vipCode, String di, String originCityCode) {
        if (!StringUtils.hasText(agentCode) || !StringUtils.hasText(vipCode)) {
            return false;
        }
        List<BkgParticipantVip> list = participantVipMapper.selectList(new LambdaQueryWrapper<BkgParticipantVip>()
                .eq(BkgParticipantVip::getAgentCode, upper(agentCode))
                .eq(BkgParticipantVip::getVipCode, upper(vipCode))
                .eq(BkgParticipantVip::getStatus, "ENABLED"));
        for (BkgParticipantVip row : list) {
            boolean diOk = "A".equalsIgnoreCase(row.getDi()) || !StringUtils.hasText(di) || row.getDi().equalsIgnoreCase(di);
            boolean cityOk = !StringUtils.hasText(row.getCityCode())
                    || (StringUtils.hasText(originCityCode) && row.getCityCode().equalsIgnoreCase(originCityCode));
            if (diOk && cityOk) {
                return true;
            }
        }
        return false;
    }

    private <T> T requireFound(T entity, String message) {
        if (entity == null) {
            throw new BusinessException(404, message);
        }
        return entity;
    }

    private String defaultStatus(String s) {
        return StringUtils.hasText(s) ? upper(s) : "ENABLED";
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private String upperOrNull(String s) {
        return StringUtils.hasText(s) ? upper(s) : null;
    }

    private Set<String> parseCsv(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(this::upper)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
