package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltAirportShareConfig;
import com.omni.flight.entity.FltRfsRoute;
import com.omni.flight.entity.FltTransitConnectRule;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightRfsRouteService;
import com.omni.flight.service.FlightTransitRuleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 机场、共享航站、RFS 卡班航线与中转衔接规则管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight")
@RequiredArgsConstructor
public class FlightAirportRouteController {

    private final FlightAirportService airportService;
    private final FlightRfsRouteService rfsRouteService;
    private final FlightTransitRuleService transitRuleService;

    /** 分页查询机场主数据 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/airports")
    public R<PageResult<FltAirport>> pageAirports(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String di) {
        return R.ok(airportService.pageAirports(pageNum, pageSize, keyword, di));
    }

    /** 新增机场 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "运力机场管理", operType = OperType.CREATE, entityClass = FltAirport.class, idExpr = "#result.data.id")
    @PostMapping("/airports")
    public R<FltAirport> createAirport(@Valid @RequestBody FlightDtos.AirportSaveRequest request) {
        return R.ok(airportService.saveAirport(null, request));
    }

    /** 更新机场 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "运力机场管理", operType = OperType.UPDATE, entityClass = FltAirport.class, idExpr = "#id")
    @PutMapping("/airports/{id}")
    public R<FltAirport> updateAirport(@PathVariable @Positive Long id,
                                       @Valid @RequestBody FlightDtos.AirportSaveRequest request) {
        return R.ok(airportService.saveAirport(id, request));
    }

    /** 删除机场 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "运力机场管理", operType = OperType.DELETE, entityClass = FltAirport.class, idExpr = "#id")
    @DeleteMapping("/airports/{id}")
    public R<Void> deleteAirport(@PathVariable @Positive Long id) {
        airportService.deleteAirport(id);
        return R.ok();
    }

    /** 查询共享航站列表 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/share-configs")
    public R<List<FltAirportShareConfig>> listShareConfigs() {
        return R.ok(airportService.listShareConfigs());
    }

    /** 新增共享航站 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "航站共享配置", operType = OperType.CREATE, entityClass = FltAirportShareConfig.class, idExpr = "#result.data.id")
    @PostMapping("/share-configs")
    public R<FltAirportShareConfig> createShareConfig(@Valid @RequestBody FlightDtos.ShareConfigSaveRequest request) {
        return R.ok(airportService.saveShareConfig(null, request));
    }

    /** 更新共享航站 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "航站共享配置", operType = OperType.UPDATE, entityClass = FltAirportShareConfig.class, idExpr = "#id")
    @PutMapping("/share-configs/{id}")
    public R<FltAirportShareConfig> updateShareConfig(@PathVariable @Positive Long id,
                                                      @Valid @RequestBody FlightDtos.ShareConfigSaveRequest request) {
        return R.ok(airportService.saveShareConfig(id, request));
    }

    /** 删除共享航站 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "航站共享配置", operType = OperType.DELETE, entityClass = FltAirportShareConfig.class, idExpr = "#id")
    @DeleteMapping("/share-configs/{id}")
    public R<Void> deleteShareConfig(@PathVariable @Positive Long id) {
        airportService.deleteShareConfig(id);
        return R.ok();
    }

    /** 查询 RFS 卡班航线列表 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/rfs-routes")
    public R<List<FltRfsRoute>> listRfsRoutes(@RequestParam(required = false) String depAirportCode,
                                              @RequestParam(required = false) String arrAirportCode) {
        return R.ok(rfsRouteService.listRoutes(depAirportCode, arrAirportCode));
    }

    /** 新增 RFS 卡班航线 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "卡班二程航线", operType = OperType.CREATE, entityClass = FltRfsRoute.class, idExpr = "#result.data.id")
    @PostMapping("/rfs-routes")
    public R<FltRfsRoute> createRfsRoute(@Valid @RequestBody FlightDtos.RfsRouteSaveRequest request) {
        return R.ok(rfsRouteService.saveRoute(null, request));
    }

    /** 更新 RFS 卡班航线 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "卡班二程航线", operType = OperType.UPDATE, entityClass = FltRfsRoute.class, idExpr = "#id")
    @PutMapping("/rfs-routes/{id}")
    public R<FltRfsRoute> updateRfsRoute(@PathVariable @Positive Long id,
                                         @Valid @RequestBody FlightDtos.RfsRouteSaveRequest request) {
        return R.ok(rfsRouteService.saveRoute(id, request));
    }

    /** 删除 RFS 卡班航线 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "卡班二程航线", operType = OperType.DELETE, entityClass = FltRfsRoute.class, idExpr = "#id")
    @DeleteMapping("/rfs-routes/{id}")
    public R<Void> deleteRfsRoute(@PathVariable @Positive Long id) {
        rfsRouteService.deleteRoute(id);
        return R.ok();
    }

    /** 查询中转衔接规则列表 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/transit-rules")
    public R<List<FltTransitConnectRule>> listTransitRules(@RequestParam(required = false) String airportCode) {
        return R.ok(transitRuleService.listRules(airportCode));
    }

    /** 新增中转衔接规则 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "中转衔接规则", operType = OperType.CREATE, entityClass = FltTransitConnectRule.class, idExpr = "#result.data.id")
    @PostMapping("/transit-rules")
    public R<FltTransitConnectRule> createTransitRule(@Valid @RequestBody FlightDtos.TransitRuleSaveRequest request) {
        return R.ok(transitRuleService.saveRule(null, request));
    }

    /** 更新中转衔接规则 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "中转衔接规则", operType = OperType.UPDATE, entityClass = FltTransitConnectRule.class, idExpr = "#id")
    @PutMapping("/transit-rules/{id}")
    public R<FltTransitConnectRule> updateTransitRule(@PathVariable @Positive Long id,
                                                      @Valid @RequestBody FlightDtos.TransitRuleSaveRequest request) {
        return R.ok(transitRuleService.saveRule(id, request));
    }

    /** 删除中转衔接规则 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "中转衔接规则", operType = OperType.DELETE, entityClass = FltTransitConnectRule.class, idExpr = "#id")
    @DeleteMapping("/transit-rules/{id}")
    public R<Void> deleteTransitRule(@PathVariable @Positive Long id) {
        transitRuleService.deleteRule(id);
        return R.ok();
    }
}
