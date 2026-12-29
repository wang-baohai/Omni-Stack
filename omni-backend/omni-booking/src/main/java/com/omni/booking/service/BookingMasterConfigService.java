package com.omni.booking.service;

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

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 订舱扩展主数据与营销组织配置中心服务接口（WP-04 新增 12 组配置）。
 *
 * @author Omni-Stack Team
 */
public interface BookingMasterConfigService {

    // ---- 机型可用板箱 ----
    List<BkgActypeUld> listActypeUlds(String actype);
    BkgActypeUld saveActypeUld(Long id, BookingSpaceEnhanceDtos.ActypeUldSaveRequest req);
    void deleteActypeUld(Long id);
    List<BkgActypeUld> resolveEffectiveActypeUlds(String actype);

    // ---- 航线管辖 ----
    List<BkgAirRouteControl> listAirRouteControls();
    BkgAirRouteControl saveAirRouteControl(Long id, BookingSpaceEnhanceDtos.AirRouteControlSaveRequest req);
    void deleteAirRouteControl(Long id);

    // ---- 包舱公司与人员 ----
    List<BkgCharterCompany> listCharterCompanies();
    BkgCharterCompany saveCharterCompany(Long id, BookingSpaceEnhanceDtos.CharterCompanySaveRequest req);
    void deleteCharterCompany(Long id);
    List<BkgCharterCompanyUser> listCharterCompanyUsers(Long companyId);
    BkgCharterCompanyUser bindCharterCompanyUser(BookingSpaceEnhanceDtos.CharterCompanyUserBindRequest req);
    void unbindCharterCompanyUser(Long id);

    // ---- 航站级禁运 ----
    List<BkgEmbargoAirport> listEmbargoAirports();
    BkgEmbargoAirport saveEmbargoAirport(Long id, BookingSpaceEnhanceDtos.EmbargoAirportSaveRequest req);
    void deleteEmbargoAirport(Long id);

    // ---- 特货分组 ----
    List<BkgSplGroup> listSplGroups();
    BkgSplGroup saveSplGroup(Long id, BookingSpaceEnhanceDtos.SplGroupSaveRequest req);
    void deleteSplGroup(Long id);
    /** 展开特货分组代码集合为实际特货代码集合 */
    Set<String> expandSplGroupCodes(String groupCodesCsv);

    // ---- BUP 协议授权 ----
    List<BkgLicenseAgreement> listLicenseAgreements();
    BkgLicenseAgreement saveLicenseAgreement(Long id, BookingSpaceEnhanceDtos.LicenseAgreementSaveRequest req);
    void deleteLicenseAgreement(Long id);
    boolean hasValidBupLicense(String participantCode, String carrierCode,
                               String depAirportCode, String arrAirportCode, LocalDate flightDate);

    // ---- 国家计量单位 ----
    List<BkgCfgUnit> listCfgUnits();
    BkgCfgUnit saveCfgUnit(Long id, BookingSpaceEnhanceDtos.CfgUnitSaveRequest req);
    void deleteCfgUnit(Long id);

    // ---- 外航预置白名单 ----
    List<BkgPreForeignFlight> listForeignFlights();
    BkgPreForeignFlight saveForeignFlight(Long id, BookingSpaceEnhanceDtos.PreForeignFlightSaveRequest req);
    void deleteForeignFlight(Long id);
    boolean isPreForeignFlightAllowed(String carrierCode, String flightNo, String origin, String dest, LocalDate date);

    // ---- 营销大区/营业点/数据权限/用户绑定 ----
    List<BkgMarketingDept> listMarketingDepts();
    BkgMarketingDept saveMarketingDept(Long id, BookingSpaceEnhanceDtos.MarketingDeptSaveRequest req);
    void deleteMarketingDept(Long id);
    List<BkgMarketingOffice> listMarketingOffices(Long deptId);
    BkgMarketingOffice saveMarketingOffice(Long id, BookingSpaceEnhanceDtos.MarketingOfficeSaveRequest req);
    void deleteMarketingOffice(Long id);
    List<BkgDataPermission> listDataPermissions();
    BkgDataPermission saveDataPermission(Long id, BookingSpaceEnhanceDtos.DataPermissionSaveRequest req);
    void deleteDataPermission(Long id);
    List<BkgUserSetting> listUserSettings();
    BkgUserSetting saveUserSetting(Long id, BookingSpaceEnhanceDtos.UserSettingSaveRequest req);
    void deleteUserSetting(Long id);

    // ---- 代理人-VIP 大客户授权 ----
    List<BkgParticipantVip> listParticipantVips();
    BkgParticipantVip saveParticipantVip(Long id, BookingSpaceEnhanceDtos.ParticipantVipSaveRequest req);
    void deleteParticipantVip(Long id);
    boolean isVipAuthorized(String agentCode, String vipCode, String di, String originCityCode);
}
