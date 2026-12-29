package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltScrLog;
import com.omni.flight.entity.FltSeason;
import com.omni.flight.entity.FltSeasonAirportScrVersion;
import com.omni.flight.entity.FltSeasonApply;
import com.omni.flight.entity.FltSeasonFlightTime;
import com.omni.flight.message.SsimScrMessage;
import com.omni.flight.service.FlightSeasonScrService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * IATA 航季、航权、国内时刻与境外 SCR/SSIM 双轨版本协调控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/season-scr")
@RequiredArgsConstructor
public class FlightSeasonScrController {

    private final FlightSeasonScrService seasonScrService;

    /** 查询航季列表 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/seasons")
    public R<List<FltSeason>> listSeasons() {
        return R.ok(seasonScrService.listSeasons());
    }

    /** 新增或更新航季 */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "航季管理", operType = OperType.CREATE)
    @PostMapping("/seasons")
    public R<FltSeason> createSeason(@Valid @RequestBody FlightSeasonScrDtos.SeasonSaveRequest request) {
        return R.ok(seasonScrService.saveSeason(null, request));
    }

    /** 自动生成未来 N 年 IATA 航季 */
    @PreAuthorize("hasAuthority('flight:schedule:generate')")
    @OperLog(module = "航季管理", operType = OperType.CREATE)
    @PostMapping("/seasons/auto-generate")
    public R<Integer> autoGenerateSeasons(@RequestParam(defaultValue = "3") int yearsAhead) {
        return R.ok(seasonScrService.autoGenerateSeasons(yearsAhead));
    }

    /** 查询航权申请 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/applies")
    public R<List<FltSeasonApply>> listApplies(@RequestParam(required = false) String flightSession,
                                               @RequestParam(required = false) String flightNo) {
        return R.ok(seasonScrService.listApplies(flightSession, flightNo));
    }

    /** 保存航权申请 */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "航权申请管理", operType = OperType.CREATE)
    @PostMapping("/applies")
    public R<FltSeasonApply> createApply(@Valid @RequestBody FlightSeasonScrDtos.SeasonApplySaveRequest request) {
        return R.ok(seasonScrService.saveApply(null, request));
    }

    /** 删除航权申请 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "航权申请管理", operType = OperType.DELETE)
    @DeleteMapping("/applies/{id}")
    public R<Void> deleteApply(@PathVariable @Positive Long id) {
        seasonScrService.deleteApply(id);
        return R.ok();
    }

    /** 查询国内时刻 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/domestic-times")
    public R<List<FltSeasonFlightTime>> listDomesticTimes(@RequestParam(required = false) String flightSession,
                                                          @RequestParam(required = false) String flightCarrierNo) {
        return R.ok(seasonScrService.listDomesticTimes(flightSession, flightCarrierNo));
    }

    /** 保存国内时刻 */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "国内航班时刻", operType = OperType.CREATE)
    @PostMapping("/domestic-times")
    public R<FltSeasonFlightTime> saveDomesticTime(
            @Valid @RequestBody FlightSeasonScrDtos.DomesticFlightTimeSaveRequest request) {
        return R.ok(seasonScrService.saveDomesticTime(null, request));
    }

    /** 确认或撤回航季国内时刻 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "国内航班时刻", operType = OperType.UPDATE)
    @PostMapping("/domestic-times/confirm")
    public R<Integer> confirmDomestic(@RequestParam String flightSession, @RequestParam boolean confirmed) {
        return R.ok(seasonScrService.confirmDomesticSeason(flightSession, confirmed));
    }

    /** 分页查询境外 SCR 记录（SAL 自动对比最新 SHL 版本标红 diff） */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/scr")
    public R<PageResult<FlightSeasonScrDtos.AirportScrVO>> pageScr(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String flightSession,
            @RequestParam(required = false) String scrType,
            @RequestParam(required = false) String scrAirport,
            @RequestParam(defaultValue = "N") String isVersion,
            @RequestParam(required = false) String versionNo,
            @RequestParam(required = false) String flightNo) {
        return R.ok(seasonScrService.pageAirportScr(
                pageNum, pageSize, flightSession, scrType, scrAirport, isVersion, versionNo, flightNo));
    }

    /** 新增境外 SCR */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "境外SCR协调", operType = OperType.CREATE)
    @PostMapping("/scr")
    public R<FlightSeasonScrDtos.AirportScrVO> createScr(
            @Valid @RequestBody FlightSeasonScrDtos.AirportScrSaveRequest request) {
        return R.ok(seasonScrService.saveAirportScr(null, request));
    }

    /** 更新境外 SCR（动作码 C 自动生成 C+R 成对变更报文） */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "境外SCR协调", operType = OperType.UPDATE)
    @PutMapping("/scr/{id}")
    public R<FlightSeasonScrDtos.AirportScrVO> updateScr(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FlightSeasonScrDtos.AirportScrSaveRequest request) {
        return R.ok(seasonScrService.saveAirportScr(id, request));
    }

    /** 删除境外 SCR */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "境外SCR协调", operType = OperType.DELETE)
    @DeleteMapping("/scr/{id}")
    public R<Void> deleteScr(@PathVariable @Positive Long id) {
        seasonScrService.deleteAirportScr(id);
        return R.ok();
    }

    /** 解析标准 SSIM/SCR 报文 */
    @PreAuthorize("hasAuthority('flight:schedule:create')")
    @OperLog(module = "SSIM报文解析", operType = OperType.CREATE)
    @PostMapping("/scr/parse")
    public R<SsimScrMessage> parseScr(@Valid @RequestBody FlightSeasonScrDtos.ScrParseRequest request) {
        return R.ok(seasonScrService.parseScrMessage(request));
    }

    /** 预览 SCR 报文 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @PostMapping("/scr/preview")
    public R<String> previewScr(@Valid @RequestBody FlightSeasonScrDtos.ScrSendRequest request) {
        return R.ok(seasonScrService.previewAndSendScr(request, false));
    }

    /** 发送 SCR 报文并落审计日志 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "SSIM报文发送", operType = OperType.UPDATE)
    @PostMapping("/scr/send")
    public R<String> sendScr(@Valid @RequestBody FlightSeasonScrDtos.ScrSendRequest request) {
        return R.ok(seasonScrService.previewAndSendScr(request, true));
    }

    /** 确认 SCR 不可变快照版本 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "SCR版本快照", operType = OperType.CREATE)
    @PostMapping("/scr/versions/confirm")
    public R<FltSeasonAirportScrVersion> confirmVersion(@RequestParam String flightSession,
                                                        @RequestParam String scrType,
                                                        @RequestParam(required = false) String remark) {
        return R.ok(seasonScrService.confirmVersion(flightSession, scrType, remark));
    }

    /** 导入历史 SCR 快照版本覆盖操作态 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "SCR版本快照", operType = OperType.UPDATE)
    @PostMapping("/scr/versions/{versionId}/import")
    public R<Integer> importVersion(@PathVariable @Positive Long versionId) {
        return R.ok(seasonScrService.importVersion(versionId));
    }

    /** 查询 SCR 历史版本列表 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/scr/versions")
    public R<List<FltSeasonAirportScrVersion>> listVersions(@RequestParam(required = false) String flightSession,
                                                            @RequestParam(required = false) String scrType) {
        return R.ok(seasonScrService.listVersions(flightSession, scrType));
    }

    /** 按连飞航班号拆分 SCR（含 overDay 周班期循环移位） */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @PostMapping("/scr/{id}/split-flight")
    public R<List<FlightSeasonScrDtos.AirportScrVO>> splitByFlight(@PathVariable @Positive Long id) {
        return R.ok(seasonScrService.splitByFlightNo(id));
    }

    /** 按周班期拆分 SCR */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @PostMapping("/scr/split-week")
    public R<List<FlightSeasonScrDtos.AirportScrVO>> splitByWeek(
            @Valid @RequestBody FlightSeasonScrDtos.ScrSplitWeekRequest request) {
        return R.ok(seasonScrService.splitByWeek(request));
    }

    /** 阶段流转：SAL -> SRD / SRD -> HDB / HDB -> 次年 SHL / 一键 KPL */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @PostMapping("/scr/stage/{action}")
    public R<Integer> stageTransition(@PathVariable String action,
                                      @RequestParam String flightSession,
                                      @RequestParam(required = false) BigDecimal minActionRate) {
        return switch (action.toLowerCase()) {
            case "sal-to-srd" -> R.ok(seasonScrService.salGenerateSrd(flightSession));
            case "srd-to-hdb" -> R.ok(seasonScrService.srdGenerateHdb(flightSession, minActionRate));
            case "hdb-to-shl" -> R.ok(seasonScrService.hdbGenerateNextShl(flightSession));
            case "auto-kpl" -> R.ok(seasonScrService.autoGenerateKpl(flightSession));
            case "auto-hdb" -> R.ok(seasonScrService.autoGenerateHdb(flightSession));
            default -> R.fail(400, "不支持的阶段流转动作: " + action);
        };
    }

    /** 查询 SCR 报文收发审计日志 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/logs")
    public R<List<FltScrLog>> listLogs(@RequestParam(required = false) String seasonCode,
                                       @RequestParam(required = false) String applyAirport) {
        return R.ok(seasonScrService.listScrLogs(seasonCode, applyAirport));
    }
}
