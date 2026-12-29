package com.omni.booking.controller;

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
import com.omni.booking.service.BookingMasterConfigService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 订舱扩展规则配置与营销域组织权限控制器（机型板箱、航线管辖、包舱公司、航站禁运、特货组、BUP授权、计量单位、外航预置、营销大区/营业点/权限/用户/VIP）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/master-configs")
@RequiredArgsConstructor
public class BookingMasterConfigController {

    private final BookingMasterConfigService masterConfigService;

    // ==================== 机型板箱 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/actype-ulds")
    public R<List<BkgActypeUld>> listActypeUlds(@RequestParam(required = false) String actype) {
        return R.ok(masterConfigService.listActypeUlds(actype));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "机型板箱配置", operType = OperType.CREATE)
    @PostMapping("/actype-ulds")
    public R<BkgActypeUld> createActypeUld(@Valid @RequestBody BookingSpaceEnhanceDtos.ActypeUldSaveRequest req) {
        return R.ok(masterConfigService.saveActypeUld(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "机型板箱配置", operType = OperType.UPDATE)
    @PutMapping("/actype-ulds/{id}")
    public R<BkgActypeUld> updateActypeUld(@PathVariable @Positive Long id,
                                           @Valid @RequestBody BookingSpaceEnhanceDtos.ActypeUldSaveRequest req) {
        return R.ok(masterConfigService.saveActypeUld(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "机型板箱配置", operType = OperType.DELETE)
    @DeleteMapping("/actype-ulds/{id}")
    public R<Void> deleteActypeUld(@PathVariable @Positive Long id) {
        masterConfigService.deleteActypeUld(id);
        return R.ok();
    }

    // ==================== 航线管辖 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/air-route-controls")
    public R<List<BkgAirRouteControl>> listAirRouteControls() {
        return R.ok(masterConfigService.listAirRouteControls());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航线管辖配置", operType = OperType.CREATE)
    @PostMapping("/air-route-controls")
    public R<BkgAirRouteControl> createAirRouteControl(
            @Valid @RequestBody BookingSpaceEnhanceDtos.AirRouteControlSaveRequest req) {
        return R.ok(masterConfigService.saveAirRouteControl(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航线管辖配置", operType = OperType.UPDATE)
    @PutMapping("/air-route-controls/{id}")
    public R<BkgAirRouteControl> updateAirRouteControl(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.AirRouteControlSaveRequest req) {
        return R.ok(masterConfigService.saveAirRouteControl(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航线管辖配置", operType = OperType.DELETE)
    @DeleteMapping("/air-route-controls/{id}")
    public R<Void> deleteAirRouteControl(@PathVariable @Positive Long id) {
        masterConfigService.deleteAirRouteControl(id);
        return R.ok();
    }

    // ==================== 包舱公司与人员 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/charter-companies")
    public R<List<BkgCharterCompany>> listCharterCompanies() {
        return R.ok(masterConfigService.listCharterCompanies());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "包舱公司管理", operType = OperType.CREATE)
    @PostMapping("/charter-companies")
    public R<BkgCharterCompany> createCharterCompany(
            @Valid @RequestBody BookingSpaceEnhanceDtos.CharterCompanySaveRequest req) {
        return R.ok(masterConfigService.saveCharterCompany(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "包舱公司管理", operType = OperType.UPDATE)
    @PutMapping("/charter-companies/{id}")
    public R<BkgCharterCompany> updateCharterCompany(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.CharterCompanySaveRequest req) {
        return R.ok(masterConfigService.saveCharterCompany(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "包舱公司管理", operType = OperType.DELETE)
    @DeleteMapping("/charter-companies/{id}")
    public R<Void> deleteCharterCompany(@PathVariable @Positive Long id) {
        masterConfigService.deleteCharterCompany(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/charter-companies/users")
    public R<List<BkgCharterCompanyUser>> listCharterCompanyUsers(@RequestParam(required = false) Long companyId) {
        return R.ok(masterConfigService.listCharterCompanyUsers(companyId));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "包舱公司人员绑定", operType = OperType.CREATE)
    @PostMapping("/charter-companies/users")
    public R<BkgCharterCompanyUser> bindCharterCompanyUser(
            @Valid @RequestBody BookingSpaceEnhanceDtos.CharterCompanyUserBindRequest req) {
        return R.ok(masterConfigService.bindCharterCompanyUser(req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "包舱公司人员解绑", operType = OperType.DELETE)
    @DeleteMapping("/charter-companies/users/{id}")
    public R<Void> unbindCharterCompanyUser(@PathVariable @Positive Long id) {
        masterConfigService.unbindCharterCompanyUser(id);
        return R.ok();
    }

    // ==================== 航站级禁运 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/embargo-airports")
    public R<List<BkgEmbargoAirport>> listEmbargoAirports() {
        return R.ok(masterConfigService.listEmbargoAirports());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航站禁运规则", operType = OperType.CREATE)
    @PostMapping("/embargo-airports")
    public R<BkgEmbargoAirport> createEmbargoAirport(
            @Valid @RequestBody BookingSpaceEnhanceDtos.EmbargoAirportSaveRequest req) {
        return R.ok(masterConfigService.saveEmbargoAirport(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航站禁运规则", operType = OperType.UPDATE)
    @PutMapping("/embargo-airports/{id}")
    public R<BkgEmbargoAirport> updateEmbargoAirport(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.EmbargoAirportSaveRequest req) {
        return R.ok(masterConfigService.saveEmbargoAirport(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航站禁运规则", operType = OperType.DELETE)
    @DeleteMapping("/embargo-airports/{id}")
    public R<Void> deleteEmbargoAirport(@PathVariable @Positive Long id) {
        masterConfigService.deleteEmbargoAirport(id);
        return R.ok();
    }

    // ==================== 特货分组 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/spl-groups")
    public R<List<BkgSplGroup>> listSplGroups() {
        return R.ok(masterConfigService.listSplGroups());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "特货分组配置", operType = OperType.CREATE)
    @PostMapping("/spl-groups")
    public R<BkgSplGroup> createSplGroup(@Valid @RequestBody BookingSpaceEnhanceDtos.SplGroupSaveRequest req) {
        return R.ok(masterConfigService.saveSplGroup(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "特货分组配置", operType = OperType.UPDATE)
    @PutMapping("/spl-groups/{id}")
    public R<BkgSplGroup> updateSplGroup(@PathVariable @Positive Long id,
                                         @Valid @RequestBody BookingSpaceEnhanceDtos.SplGroupSaveRequest req) {
        return R.ok(masterConfigService.saveSplGroup(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "特货分组配置", operType = OperType.DELETE)
    @DeleteMapping("/spl-groups/{id}")
    public R<Void> deleteSplGroup(@PathVariable @Positive Long id) {
        masterConfigService.deleteSplGroup(id);
        return R.ok();
    }

    // ==================== BUP 协议授权 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/license-agreements")
    public R<List<BkgLicenseAgreement>> listLicenseAgreements() {
        return R.ok(masterConfigService.listLicenseAgreements());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "BUP协议授权", operType = OperType.CREATE)
    @PostMapping("/license-agreements")
    public R<BkgLicenseAgreement> createLicenseAgreement(
            @Valid @RequestBody BookingSpaceEnhanceDtos.LicenseAgreementSaveRequest req) {
        return R.ok(masterConfigService.saveLicenseAgreement(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "BUP协议授权", operType = OperType.UPDATE)
    @PutMapping("/license-agreements/{id}")
    public R<BkgLicenseAgreement> updateLicenseAgreement(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.LicenseAgreementSaveRequest req) {
        return R.ok(masterConfigService.saveLicenseAgreement(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "BUP协议授权", operType = OperType.DELETE)
    @DeleteMapping("/license-agreements/{id}")
    public R<Void> deleteLicenseAgreement(@PathVariable @Positive Long id) {
        masterConfigService.deleteLicenseAgreement(id);
        return R.ok();
    }

    // ==================== 国家计量单位 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/cfg-units")
    public R<List<BkgCfgUnit>> listCfgUnits() {
        return R.ok(masterConfigService.listCfgUnits());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "国家计量单位", operType = OperType.CREATE)
    @PostMapping("/cfg-units")
    public R<BkgCfgUnit> createCfgUnit(@Valid @RequestBody BookingSpaceEnhanceDtos.CfgUnitSaveRequest req) {
        return R.ok(masterConfigService.saveCfgUnit(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "国家计量单位", operType = OperType.UPDATE)
    @PutMapping("/cfg-units/{id}")
    public R<BkgCfgUnit> updateCfgUnit(@PathVariable @Positive Long id,
                                       @Valid @RequestBody BookingSpaceEnhanceDtos.CfgUnitSaveRequest req) {
        return R.ok(masterConfigService.saveCfgUnit(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "国家计量单位", operType = OperType.DELETE)
    @DeleteMapping("/cfg-units/{id}")
    public R<Void> deleteCfgUnit(@PathVariable @Positive Long id) {
        masterConfigService.deleteCfgUnit(id);
        return R.ok();
    }

    // ==================== 外航预置白名单 ====================

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/foreign-flights")
    public R<List<BkgPreForeignFlight>> listForeignFlights() {
        return R.ok(masterConfigService.listForeignFlights());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "外航预置白名单", operType = OperType.CREATE)
    @PostMapping("/foreign-flights")
    public R<BkgPreForeignFlight> createForeignFlight(
            @Valid @RequestBody BookingSpaceEnhanceDtos.PreForeignFlightSaveRequest req) {
        return R.ok(masterConfigService.saveForeignFlight(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "外航预置白名单", operType = OperType.UPDATE)
    @PutMapping("/foreign-flights/{id}")
    public R<BkgPreForeignFlight> updateForeignFlight(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.PreForeignFlightSaveRequest req) {
        return R.ok(masterConfigService.saveForeignFlight(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "外航预置白名单", operType = OperType.DELETE)
    @DeleteMapping("/foreign-flights/{id}")
    public R<Void> deleteForeignFlight(@PathVariable @Positive Long id) {
        masterConfigService.deleteForeignFlight(id);
        return R.ok();
    }

    // ==================== 营销大区/营业点/权限/用户绑定/VIP ====================

    @PreAuthorize("hasAuthority('booking:marketing:list')")
    @GetMapping("/marketing-depts")
    public R<List<BkgMarketingDept>> listMarketingDepts() {
        return R.ok(masterConfigService.listMarketingDepts());
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @OperLog(module = "营销大区管理", operType = OperType.CREATE)
    @PostMapping("/marketing-depts")
    public R<BkgMarketingDept> createMarketingDept(
            @Valid @RequestBody BookingSpaceEnhanceDtos.MarketingDeptSaveRequest req) {
        return R.ok(masterConfigService.saveMarketingDept(null, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PutMapping("/marketing-depts/{id}")
    public R<BkgMarketingDept> updateMarketingDept(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.MarketingDeptSaveRequest req) {
        return R.ok(masterConfigService.saveMarketingDept(id, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @DeleteMapping("/marketing-depts/{id}")
    public R<Void> deleteMarketingDept(@PathVariable @Positive Long id) {
        masterConfigService.deleteMarketingDept(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('booking:marketing:list')")
    @GetMapping("/marketing-offices")
    public R<List<BkgMarketingOffice>> listMarketingOffices(@RequestParam(required = false) Long deptId) {
        return R.ok(masterConfigService.listMarketingOffices(deptId));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PostMapping("/marketing-offices")
    public R<BkgMarketingOffice> createMarketingOffice(
            @Valid @RequestBody BookingSpaceEnhanceDtos.MarketingOfficeSaveRequest req) {
        return R.ok(masterConfigService.saveMarketingOffice(null, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PutMapping("/marketing-offices/{id}")
    public R<BkgMarketingOffice> updateMarketingOffice(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.MarketingOfficeSaveRequest req) {
        return R.ok(masterConfigService.saveMarketingOffice(id, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @DeleteMapping("/marketing-offices/{id}")
    public R<Void> deleteMarketingOffice(@PathVariable @Positive Long id) {
        masterConfigService.deleteMarketingOffice(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('booking:marketing:list')")
    @GetMapping("/data-permissions")
    public R<List<BkgDataPermission>> listDataPermissions() {
        return R.ok(masterConfigService.listDataPermissions());
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PostMapping("/data-permissions")
    public R<BkgDataPermission> createDataPermission(
            @Valid @RequestBody BookingSpaceEnhanceDtos.DataPermissionSaveRequest req) {
        return R.ok(masterConfigService.saveDataPermission(null, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PutMapping("/data-permissions/{id}")
    public R<BkgDataPermission> updateDataPermission(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.DataPermissionSaveRequest req) {
        return R.ok(masterConfigService.saveDataPermission(id, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @DeleteMapping("/data-permissions/{id}")
    public R<Void> deleteDataPermission(@PathVariable @Positive Long id) {
        masterConfigService.deleteDataPermission(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('booking:marketing:list')")
    @GetMapping("/user-settings")
    public R<List<BkgUserSetting>> listUserSettings() {
        return R.ok(masterConfigService.listUserSettings());
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PostMapping("/user-settings")
    public R<BkgUserSetting> saveUserSetting(
            @Valid @RequestBody BookingSpaceEnhanceDtos.UserSettingSaveRequest req) {
        return R.ok(masterConfigService.saveUserSetting(null, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @PutMapping("/user-settings/{id}")
    public R<BkgUserSetting> updateUserSetting(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.UserSettingSaveRequest req) {
        return R.ok(masterConfigService.saveUserSetting(id, req));
    }

    @PreAuthorize("hasAuthority('booking:marketing:write')")
    @DeleteMapping("/user-settings/{id}")
    public R<Void> deleteUserSetting(@PathVariable @Positive Long id) {
        masterConfigService.deleteUserSetting(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/participant-vips")
    public R<List<BkgParticipantVip>> listParticipantVips() {
        return R.ok(masterConfigService.listParticipantVips());
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @PostMapping("/participant-vips")
    public R<BkgParticipantVip> createParticipantVip(
            @Valid @RequestBody BookingSpaceEnhanceDtos.ParticipantVipSaveRequest req) {
        return R.ok(masterConfigService.saveParticipantVip(null, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @PutMapping("/participant-vips/{id}")
    public R<BkgParticipantVip> updateParticipantVip(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingSpaceEnhanceDtos.ParticipantVipSaveRequest req) {
        return R.ok(masterConfigService.saveParticipantVip(id, req));
    }

    @PreAuthorize("hasAuthority('booking:rule:write')")
    @DeleteMapping("/participant-vips/{id}")
    public R<Void> deleteParticipantVip(@PathVariable @Positive Long id) {
        masterConfigService.deleteParticipantVip(id);
        return R.ok();
    }
}
