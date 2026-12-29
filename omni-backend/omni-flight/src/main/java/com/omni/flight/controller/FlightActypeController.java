package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltActype;
import com.omni.flight.entity.FltAirportWorkConfig;
import com.omni.flight.service.FlightActypeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 机型、货舱、舱门物理约束与机场宵禁时间窗控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/actypes")
@RequiredArgsConstructor
public class FlightActypeController {

    private final FlightActypeService actypeService;

    /** 分页查询机型约束 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping
    public R<PageResult<FltActype>> pageActypes(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String bodyType) {
        return R.ok(actypeService.pageActypes(pageNum, pageSize, keyword, bodyType));
    }

    /** 按机型代码查询完整物理约束（含货舱、舱门最大宽高与地板承重） */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/code/{actypeCode}/constraints")
    public R<FlightSeasonScrDtos.ActypeConstraintVO> getConstraints(@PathVariable @NotBlank String actypeCode) {
        return R.ok(actypeService.getConstraintsByCode(actypeCode));
    }

    /** 新增机型约束 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型物理约束", operType = OperType.CREATE, entityClass = FltActype.class, idExpr = "#result.data.id")
    @PostMapping
    public R<FltActype> createActype(@Valid @RequestBody FlightSeasonScrDtos.ActypeSaveRequest request) {
        return R.ok(actypeService.saveActype(null, request));
    }

    /** 更新机型约束 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型物理约束", operType = OperType.UPDATE, entityClass = FltActype.class, idExpr = "#id")
    @PutMapping("/{id}")
    public R<FltActype> updateActype(@PathVariable @Positive Long id,
                                     @Valid @RequestBody FlightSeasonScrDtos.ActypeSaveRequest request) {
        return R.ok(actypeService.saveActype(id, request));
    }

    /** 删除机型约束（级联删除货舱与舱门） */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型物理约束", operType = OperType.DELETE, entityClass = FltActype.class, idExpr = "#id")
    @DeleteMapping("/{id}")
    public R<Void> deleteActype(@PathVariable @Positive Long id) {
        actypeService.deleteActype(id);
        return R.ok();
    }

    /** 查询指定机型的货舱及舱门列表 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/{actypeId}/cabins")
    public R<List<FlightSeasonScrDtos.ActypeCabinVO>> listCabins(@PathVariable @Positive Long actypeId) {
        return R.ok(actypeService.listCabins(actypeId));
    }

    /** 新增货舱及舱门 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型货舱约束", operType = OperType.CREATE)
    @PostMapping("/cabins")
    public R<FlightSeasonScrDtos.ActypeCabinVO> createCabin(
            @Valid @RequestBody FlightSeasonScrDtos.ActypeCabinSaveRequest request) {
        return R.ok(actypeService.saveCabin(null, request));
    }

    /** 更新货舱及舱门 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型货舱约束", operType = OperType.UPDATE)
    @PutMapping("/cabins/{cabinId}")
    public R<FlightSeasonScrDtos.ActypeCabinVO> updateCabin(
            @PathVariable @Positive Long cabinId,
            @Valid @RequestBody FlightSeasonScrDtos.ActypeCabinSaveRequest request) {
        return R.ok(actypeService.saveCabin(cabinId, request));
    }

    /** 删除货舱 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型货舱约束", operType = OperType.DELETE)
    @DeleteMapping("/cabins/{cabinId}")
    public R<Void> deleteCabin(@PathVariable @Positive Long cabinId) {
        actypeService.deleteCabin(cabinId);
        return R.ok();
    }

    /** 查询机场宵禁/作业时间窗 */
    @PreAuthorize("hasAuthority('flight:airport:list')")
    @GetMapping("/work-configs")
    public R<List<FltAirportWorkConfig>> listWorkConfigs(@RequestParam(required = false) String airportCode) {
        return R.ok(actypeService.listWorkConfigs(airportCode));
    }

    /** 保存机场宵禁/作业时间窗 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机场宵禁时间窗", operType = OperType.CREATE)
    @PostMapping("/work-configs")
    public R<FltAirportWorkConfig> createWorkConfig(
            @Valid @RequestBody FlightSeasonScrDtos.AirportWorkConfigSaveRequest request) {
        return R.ok(actypeService.saveWorkConfig(null, request));
    }

    /** 更新机场宵禁/作业时间窗 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机场宵禁时间窗", operType = OperType.UPDATE)
    @PutMapping("/work-configs/{id}")
    public R<FltAirportWorkConfig> updateWorkConfig(
            @PathVariable @Positive Long id,
            @Valid @RequestBody FlightSeasonScrDtos.AirportWorkConfigSaveRequest request) {
        return R.ok(actypeService.saveWorkConfig(id, request));
    }

    /** 删除机场宵禁/作业时间窗 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机场宵禁时间窗", operType = OperType.DELETE)
    @DeleteMapping("/work-configs/{id}")
    public R<Void> deleteWorkConfig(@PathVariable @Positive Long id) {
        actypeService.deleteWorkConfig(id);
        return R.ok();
    }
}
