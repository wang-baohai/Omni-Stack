package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAgentMinCharge;
import com.omni.pricing.entity.PrcAreaPrecision;
import com.omni.pricing.entity.PrcFxRate;
import com.omni.pricing.entity.PrcGroup;
import com.omni.pricing.entity.PrcLineMinWeight;
import com.omni.pricing.entity.PrcSerialConfig;
import com.omni.pricing.entity.PrcUldBaseWeight;
import com.omni.pricing.entity.PrcWeightLevel;
import com.omni.pricing.service.AreaPrecisionService;
import com.omni.pricing.service.CurrencyExchangeService;
import com.omni.pricing.service.PricingGroupService;
import com.omni.pricing.service.PricingMasterDataService;
import com.omni.pricing.service.PricingSerialService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 运价主数据与计费参数底座统一控制器（分组、重量等级/密度比、ULD 基重、区域精度、航线最低重、代理最低费、汇率与流水号）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/master-data")
@RequiredArgsConstructor
public class PricingMasterDataController {

    private final PricingGroupService groupService;
    private final PricingMasterDataService masterDataService;
    private final AreaPrecisionService areaPrecisionService;
    private final CurrencyExchangeService currencyExchangeService;
    private final PricingSerialService serialService;

    // ==================== 1. 多态分组（含 INCLUDE/EXCLUDE、引用锁与三级缓存失效） ====================

    /** 分页查询分组与成员 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/groups")
    public R<PageResult<PricingMasterDataDtos.GroupDetailVO>> pageGroups(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String groupType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status) {
        return R.ok(groupService.pageGroups(pageNum, pageSize, groupType, keyword, status));
    }

    /** 查询分组详情与成员（用于弹窗下钻） */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/groups/{id}")
    public R<PricingMasterDataDtos.GroupDetailVO> getGroup(@PathVariable @Positive Long id) {
        return R.ok(groupService.getGroupDetail(id));
    }

    /** 新增分组 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价分组管理", operType = OperType.CREATE, entityClass = PrcGroup.class, idExpr = "#result.data.id")
    @PostMapping("/groups")
    public R<PricingMasterDataDtos.GroupDetailVO> createGroup(@Valid @RequestBody PricingMasterDataDtos.GroupSaveRequest request) {
        return R.ok(groupService.saveGroup(null, request));
    }

    /** 更新分组 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价分组管理", operType = OperType.UPDATE, entityClass = PrcGroup.class, idExpr = "#id")
    @PutMapping("/groups/{id}")
    public R<PricingMasterDataDtos.GroupDetailVO> updateGroup(@PathVariable @Positive Long id,
                                                              @Valid @RequestBody PricingMasterDataDtos.GroupSaveRequest request) {
        return R.ok(groupService.saveGroup(id, request));
    }

    /** 删除分组 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价分组管理", operType = OperType.DELETE, entityClass = PrcGroup.class, idExpr = "#id")
    @DeleteMapping("/groups/{id}")
    public R<Void> deleteGroup(@PathVariable @Positive Long id) {
        groupService.deleteGroup(id);
        return R.ok();
    }

    // ==================== 2. 重量等级与密度比模板 ====================

    /** 分页查询重量等级与密度比模板 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/weight-levels")
    public R<PageResult<PricingMasterDataDtos.WeightLevelDetailVO>> pageWeightLevels(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String levelType,
            @RequestParam(required = false) String di) {
        return R.ok(masterDataService.pageWeightLevels(pageNum, pageSize, levelType, di));
    }

    /** 新增重量等级/密度比模板 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "重量等级模板", operType = OperType.CREATE, entityClass = PrcWeightLevel.class, idExpr = "#result.data.id")
    @PostMapping("/weight-levels")
    public R<PricingMasterDataDtos.WeightLevelDetailVO> createWeightLevel(
            @Valid @RequestBody PricingMasterDataDtos.WeightLevelSaveRequest request) {
        return R.ok(masterDataService.saveWeightLevel(null, request));
    }

    /** 更新重量等级/密度比模板 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "重量等级模板", operType = OperType.UPDATE, entityClass = PrcWeightLevel.class, idExpr = "#id")
    @PutMapping("/weight-levels/{id}")
    public R<PricingMasterDataDtos.WeightLevelDetailVO> updateWeightLevel(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PricingMasterDataDtos.WeightLevelSaveRequest request) {
        return R.ok(masterDataService.saveWeightLevel(id, request));
    }

    /** 删除重量等级/密度比模板 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "重量等级模板", operType = OperType.DELETE, entityClass = PrcWeightLevel.class, idExpr = "#id")
    @DeleteMapping("/weight-levels/{id}")
    public R<Void> deleteWeightLevel(@PathVariable @Positive Long id) {
        masterDataService.deleteWeightLevel(id);
        return R.ok();
    }

    // ==================== 3. ULD 基重与变更历史 ====================

    /** 分页查询 ULD 基重 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/uld-base-weights")
    public R<PageResult<PricingMasterDataDtos.UldBaseWeightVO>> pageUldBaseWeights(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String uldType,
            @RequestParam(required = false) String di) {
        return R.ok(masterDataService.pageUldBaseWeights(pageNum, pageSize, uldType, di));
    }

    /** 新增 ULD 基重 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "ULD基重管理", operType = OperType.CREATE, entityClass = PrcUldBaseWeight.class, idExpr = "#result.data.id")
    @PostMapping("/uld-base-weights")
    public R<PricingMasterDataDtos.UldBaseWeightVO> createUldBaseWeight(
            @Valid @RequestBody PricingMasterDataDtos.UldBaseWeightSaveRequest request) {
        return R.ok(masterDataService.saveUldBaseWeight(null, request));
    }

    /** 更新 ULD 基重（自动记录变更历史） */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "ULD基重管理", operType = OperType.UPDATE, entityClass = PrcUldBaseWeight.class, idExpr = "#id")
    @PutMapping("/uld-base-weights/{id}")
    public R<PricingMasterDataDtos.UldBaseWeightVO> updateUldBaseWeight(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PricingMasterDataDtos.UldBaseWeightSaveRequest request) {
        return R.ok(masterDataService.saveUldBaseWeight(id, request));
    }

    /** 删除 ULD 基重 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "ULD基重管理", operType = OperType.DELETE, entityClass = PrcUldBaseWeight.class, idExpr = "#id")
    @DeleteMapping("/uld-base-weights/{id}")
    public R<Void> deleteUldBaseWeight(@PathVariable @Positive Long id) {
        masterDataService.deleteUldBaseWeight(id);
        return R.ok();
    }

    /** 查询 ULD 基重变更留痕历史 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/uld-base-weights/{id}/logs")
    public R<List<PricingMasterDataDtos.UldBaseWeightLogVO>> listUldBaseWeightLogs(@PathVariable @Positive Long id) {
        return R.ok(masterDataService.listUldBaseWeightLogs(id));
    }

    // ==================== 4. 航线最低重 & 代理人最低运费 ====================

    /** 分页查询航线最低计费重量 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/line-min-weights")
    public R<PageResult<PrcLineMinWeight>> pageLineMinWeights(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest) {
        return R.ok(masterDataService.pageLineMinWeights(pageNum, pageSize, origin, dest));
    }

    /** 新增航线最低计费重量 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "航线最低重配置", operType = OperType.CREATE, entityClass = PrcLineMinWeight.class, idExpr = "#result.data.id")
    @PostMapping("/line-min-weights")
    public R<PrcLineMinWeight> createLineMinWeight(@Valid @RequestBody PricingMasterDataDtos.LineMinWeightSaveRequest request) {
        return R.ok(masterDataService.saveLineMinWeight(null, request));
    }

    /** 更新航线最低计费重量 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "航线最低重配置", operType = OperType.UPDATE, entityClass = PrcLineMinWeight.class, idExpr = "#id")
    @PutMapping("/line-min-weights/{id}")
    public R<PrcLineMinWeight> updateLineMinWeight(@PathVariable @Positive Long id,
                                                   @Valid @RequestBody PricingMasterDataDtos.LineMinWeightSaveRequest request) {
        return R.ok(masterDataService.saveLineMinWeight(id, request));
    }

    /** 删除航线最低计费重量 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "航线最低重配置", operType = OperType.DELETE, entityClass = PrcLineMinWeight.class, idExpr = "#id")
    @DeleteMapping("/line-min-weights/{id}")
    public R<Void> deleteLineMinWeight(@PathVariable @Positive Long id) {
        masterDataService.deleteLineMinWeight(id);
        return R.ok();
    }

    /** 分页查询代理人最低运费 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/agent-min-charges")
    public R<PageResult<PrcAgentMinCharge>> pageAgentMinCharges(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String agentSixCode,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest) {
        return R.ok(masterDataService.pageAgentMinCharges(pageNum, pageSize, agentSixCode, origin, dest));
    }

    /** 新增代理人最低运费 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "代理最低运费配置", operType = OperType.CREATE, entityClass = PrcAgentMinCharge.class, idExpr = "#result.data.id")
    @PostMapping("/agent-min-charges")
    public R<PrcAgentMinCharge> createAgentMinCharge(@Valid @RequestBody PricingMasterDataDtos.AgentMinChargeSaveRequest request) {
        return R.ok(masterDataService.saveAgentMinCharge(null, request));
    }

    /** 更新代理人最低运费 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "代理最低运费配置", operType = OperType.UPDATE, entityClass = PrcAgentMinCharge.class, idExpr = "#id")
    @PutMapping("/agent-min-charges/{id}")
    public R<PrcAgentMinCharge> updateAgentMinCharge(@PathVariable @Positive Long id,
                                                     @Valid @RequestBody PricingMasterDataDtos.AgentMinChargeSaveRequest request) {
        return R.ok(masterDataService.saveAgentMinCharge(id, request));
    }

    /** 删除代理人最低运费 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "代理最低运费配置", operType = OperType.DELETE, entityClass = PrcAgentMinCharge.class, idExpr = "#id")
    @DeleteMapping("/agent-min-charges/{id}")
    public R<Void> deleteAgentMinCharge(@PathVariable @Positive Long id) {
        masterDataService.deleteAgentMinCharge(id);
        return R.ok();
    }

    // ==================== 5. 区域计费精度 ====================

    /** 分页查询区域计费精度配置 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/area-precisions")
    public R<PageResult<PrcAreaPrecision>> pageAreaPrecisions(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String areaCode,
            @RequestParam(required = false) String currencyCode,
            @RequestParam(required = false) String sceneType) {
        return R.ok(areaPrecisionService.pagePrecisions(pageNum, pageSize, areaCode, currencyCode, sceneType));
    }

    /** 新增区域精度配置 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "区域精度配置", operType = OperType.CREATE, entityClass = PrcAreaPrecision.class, idExpr = "#result.data.id")
    @PostMapping("/area-precisions")
    public R<PrcAreaPrecision> createAreaPrecision(@Valid @RequestBody PricingMasterDataDtos.AreaPrecisionSaveRequest request) {
        return R.ok(areaPrecisionService.savePrecision(null, request));
    }

    /** 更新区域精度配置 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "区域精度配置", operType = OperType.UPDATE, entityClass = PrcAreaPrecision.class, idExpr = "#id")
    @PutMapping("/area-precisions/{id}")
    public R<PrcAreaPrecision> updateAreaPrecision(@PathVariable @Positive Long id,
                                                   @Valid @RequestBody PricingMasterDataDtos.AreaPrecisionSaveRequest request) {
        return R.ok(areaPrecisionService.savePrecision(id, request));
    }

    /** 删除区域精度配置 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "区域精度配置", operType = OperType.DELETE, entityClass = PrcAreaPrecision.class, idExpr = "#id")
    @DeleteMapping("/area-precisions/{id}")
    public R<Void> deleteAreaPrecision(@PathVariable @Positive Long id) {
        areaPrecisionService.deletePrecision(id);
        return R.ok();
    }

    // ==================== 6. 30 天三跳汇率与在线试算 ====================

    /** 分页查询运价汇率 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/fx-rates")
    public R<PageResult<PrcFxRate>> pageFxRates(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String fromCurrency,
            @RequestParam(required = false) String toCurrency,
            @RequestParam(required = false) String status) {
        return R.ok(currencyExchangeService.pageRates(pageNum, pageSize, fromCurrency, toCurrency, status));
    }

    /** 新增汇率 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价汇率管理", operType = OperType.CREATE, entityClass = PrcFxRate.class, idExpr = "#result.data.id")
    @PostMapping("/fx-rates")
    public R<PrcFxRate> createFxRate(@Valid @RequestBody PricingMasterDataDtos.FxRateSaveRequest request) {
        return R.ok(currencyExchangeService.saveRate(null, request));
    }

    /** 更新汇率 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价汇率管理", operType = OperType.UPDATE, entityClass = PrcFxRate.class, idExpr = "#id")
    @PutMapping("/fx-rates/{id}")
    public R<PrcFxRate> updateFxRate(@PathVariable @Positive Long id,
                                     @Valid @RequestBody PricingMasterDataDtos.FxRateSaveRequest request) {
        return R.ok(currencyExchangeService.saveRate(id, request));
    }

    /** 删除汇率 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价汇率管理", operType = OperType.DELETE, entityClass = PrcFxRate.class, idExpr = "#id")
    @DeleteMapping("/fx-rates/{id}")
    public R<Void> deleteFxRate(@PathVariable @Positive Long id) {
        currencyExchangeService.deleteRate(id);
        return R.ok();
    }

    /** 在线三跳汇率试算（直兑 → 逆兑 → CNY 桥接） */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/fx-rates/convert")
    public R<PricingMasterDataDtos.FxConvertResult> convertFx(
            @RequestParam String fromCurrency,
            @RequestParam String toCurrency,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate asOfDate) {
        return R.ok(currencyExchangeService.convert(fromCurrency, toCurrency, amount, asOfDate));
    }

    // ==================== 7. 业务流水号配置 ====================

    /** 查询流水号配置列表 */
    @PreAuthorize("hasAuthority('pricing:master:list')")
    @GetMapping("/serial-configs")
    public R<List<PrcSerialConfig>> listSerialConfigs() {
        return R.ok(serialService.listConfigs());
    }

    /** 保存流水号配置 */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @OperLog(module = "运价流水号配置", operType = OperType.UPDATE, entityClass = PrcSerialConfig.class, idExpr = "#result.data.id")
    @PostMapping("/serial-configs")
    public R<PrcSerialConfig> saveSerialConfig(@Valid @RequestBody PricingMasterDataDtos.SerialConfigSaveRequest request) {
        return R.ok(serialService.saveConfig(null, request));
    }

    /** 生成下一个业务流水号（预演/分配） */
    @PreAuthorize("hasAuthority('pricing:master:write')")
    @PostMapping("/serial-configs/{bizType}/next")
    public R<String> nextSerial(@PathVariable String bizType) {
        return R.ok(serialService.nextSerial(bizType));
    }
}
