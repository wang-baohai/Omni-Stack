package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.entity.PrcAdjustThreshold;
import com.omni.pricing.entity.PrcAwbAdditionalFee;
import com.omni.pricing.entity.PrcAwbAdjustRate;
import com.omni.pricing.entity.PrcExtraChargeRate;
import com.omni.pricing.entity.PrcGuideGenConfig;
import com.omni.pricing.entity.PrcGuideRate;
import com.omni.pricing.entity.PrcRuleBottomMatch;
import com.omni.pricing.entity.PrcRuleLinkage;
import com.omni.pricing.entity.PrcRuleMatchPriority;
import com.omni.pricing.entity.PrcRuleTactExtra;
import com.omni.pricing.entity.PrcSpecialCargoRate;
import com.omni.pricing.entity.PrcTactRate;
import com.omni.pricing.service.PricingSpecialTariffService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * TACT 公布运价、特货倍率、杂费服务费、运单调整、销售指导价与 4 类算价规则控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/special")
@RequiredArgsConstructor
public class PricingSpecialTariffController {

    private final PricingSpecialTariffService service;

    // ==================== 1. TACT ====================

    @PreAuthorize("hasAuthority('pricing:tact:list')")
    @GetMapping("/tact-rates")
    public R<PageResult<PrcTactRate>> pageTactRates(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String di,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest,
            @RequestParam(required = false) String period) {
        return R.ok(service.pageTactRates(pageNum, pageSize, di, origin, dest, period));
    }

    @PreAuthorize("hasAuthority('pricing:tact:write')")
    @OperLog(module = "TACT公布运价", operType = OperType.CREATE, entityClass = PrcTactRate.class, idExpr = "#result.data.id")
    @PostMapping("/tact-rates")
    public R<PrcTactRate> createTactRate(@Valid @RequestBody PricingSpecialDtos.TactRateSaveRequest req) {
        return R.ok(service.saveTactRate(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:tact:write')")
    @OperLog(module = "TACT公布运价", operType = OperType.UPDATE, entityClass = PrcTactRate.class, idExpr = "#id")
    @PutMapping("/tact-rates/{id}")
    public R<PrcTactRate> updateTactRate(@PathVariable @Positive Long id,
                                         @Valid @RequestBody PricingSpecialDtos.TactRateSaveRequest req) {
        return R.ok(service.saveTactRate(id, req));
    }

    @PreAuthorize("hasAuthority('pricing:tact:write')")
    @OperLog(module = "TACT公布运价", operType = OperType.DELETE, entityClass = PrcTactRate.class, idExpr = "#id")
    @DeleteMapping("/tact-rates/{id}")
    public R<Void> deleteTactRate(@PathVariable @Positive Long id) {
        service.deleteTactRate(id);
        return R.ok();
    }

    // ==================== 2. 特货 N/M 倍率 ====================

    @PreAuthorize("hasAuthority('pricing:tact:list')")
    @GetMapping("/special-cargos")
    public R<PageResult<PrcSpecialCargoRate>> pageSpecialCargos(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String di,
            @RequestParam(required = false) String splCode) {
        return R.ok(service.pageSpecialCargoRates(pageNum, pageSize, di, splCode));
    }

    @PreAuthorize("hasAuthority('pricing:tact:write')")
    @OperLog(module = "特货倍率管理", operType = OperType.CREATE, entityClass = PrcSpecialCargoRate.class, idExpr = "#result.data.id")
    @PostMapping("/special-cargos")
    public R<PrcSpecialCargoRate> createSpecialCargo(@Valid @RequestBody PricingSpecialDtos.SpecialCargoSaveRequest req) {
        return R.ok(service.saveSpecialCargoRate(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:tact:write')")
    @OperLog(module = "特货倍率管理", operType = OperType.UPDATE, entityClass = PrcSpecialCargoRate.class, idExpr = "#id")
    @PutMapping("/special-cargos/{id}")
    public R<PrcSpecialCargoRate> updateSpecialCargo(@PathVariable @Positive Long id,
                                                     @Valid @RequestBody PricingSpecialDtos.SpecialCargoSaveRequest req) {
        return R.ok(service.saveSpecialCargoRate(id, req));
    }

    @PreAuthorize("hasAuthority('pricing:tact:write')")
    @OperLog(module = "特货倍率管理", operType = OperType.DELETE, entityClass = PrcSpecialCargoRate.class, idExpr = "#id")
    @DeleteMapping("/special-cargos/{id}")
    public R<Void> deleteSpecialCargo(@PathVariable @Positive Long id) {
        service.deleteSpecialCargoRate(id);
        return R.ok();
    }

    // ==================== 3. 杂费与服务费 ====================

    @PreAuthorize("hasAuthority('pricing:extra:list')")
    @GetMapping("/extra-charges")
    public R<PageResult<PrcExtraChargeRate>> pageExtraCharges(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String di,
            @RequestParam(required = false) String extraCode,
            @RequestParam(required = false) String chargeCategory) {
        return R.ok(service.pageExtraChargeRates(pageNum, pageSize, di, extraCode, chargeCategory));
    }

    @PreAuthorize("hasAuthority('pricing:extra:write')")
    @OperLog(module = "杂费与服务费", operType = OperType.CREATE, entityClass = PrcExtraChargeRate.class, idExpr = "#result.data.id")
    @PostMapping("/extra-charges")
    public R<PrcExtraChargeRate> createExtraCharge(@Valid @RequestBody PricingSpecialDtos.ExtraChargeSaveRequest req) {
        return R.ok(service.saveExtraChargeRate(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:extra:write')")
    @OperLog(module = "杂费与服务费", operType = OperType.UPDATE, entityClass = PrcExtraChargeRate.class, idExpr = "#id")
    @PutMapping("/extra-charges/{id}")
    public R<PrcExtraChargeRate> updateExtraCharge(@PathVariable @Positive Long id,
                                                   @Valid @RequestBody PricingSpecialDtos.ExtraChargeSaveRequest req) {
        return R.ok(service.saveExtraChargeRate(id, req));
    }

    @PreAuthorize("hasAuthority('pricing:extra:write')")
    @OperLog(module = "杂费与服务费", operType = OperType.DELETE, entityClass = PrcExtraChargeRate.class, idExpr = "#id")
    @DeleteMapping("/extra-charges/{id}")
    public R<Void> deleteExtraCharge(@PathVariable @Positive Long id) {
        service.deleteExtraChargeRate(id);
        return R.ok();
    }

    // ==================== 4. 运单账前/账后/额外费用调整 & 阈值 ====================

    @PreAuthorize("hasAuthority('pricing:adjust:list')")
    @GetMapping("/awb-adjusts")
    public R<PageResult<PrcAwbAdjustRate>> pageAwbAdjusts(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String adjustType,
            @RequestParam(required = false) String awbNo) {
        return R.ok(service.pageAwbAdjusts(pageNum, pageSize, adjustType, awbNo));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "运单账前账后调整", operType = OperType.CREATE, entityClass = PrcAwbAdjustRate.class, idExpr = "#result.data.id")
    @PostMapping("/awb-adjusts")
    public R<PrcAwbAdjustRate> createAwbAdjust(@Valid @RequestBody PricingSpecialDtos.AwbAdjustSaveRequest req) {
        return R.ok(service.saveAwbAdjust(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "运单账前账后调整", operType = OperType.UPDATE, entityClass = PrcAwbAdjustRate.class, idExpr = "#id")
    @PutMapping("/awb-adjusts/{id}")
    public R<PrcAwbAdjustRate> updateAwbAdjust(@PathVariable @Positive Long id,
                                               @Valid @RequestBody PricingSpecialDtos.AwbAdjustSaveRequest req) {
        return R.ok(service.saveAwbAdjust(id, req));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "运单账前账后调整", operType = OperType.DELETE, entityClass = PrcAwbAdjustRate.class, idExpr = "#id")
    @DeleteMapping("/awb-adjusts/{id}")
    public R<Void> deleteAwbAdjust(@PathVariable @Positive Long id) {
        service.deleteAwbAdjust(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:adjust:list')")
    @GetMapping("/additional-fees")
    public R<PageResult<PrcAwbAdditionalFee>> pageAdditionalFees(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String awbNo) {
        return R.ok(service.pageAdditionalFees(pageNum, pageSize, awbNo));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "运单额外费用", operType = OperType.CREATE, entityClass = PrcAwbAdditionalFee.class, idExpr = "#result.data.id")
    @PostMapping("/additional-fees")
    public R<PrcAwbAdditionalFee> createAdditionalFee(@Valid @RequestBody PricingSpecialDtos.AwbAdditionalFeeSaveRequest req) {
        return R.ok(service.saveAdditionalFee(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "运单额外费用", operType = OperType.DELETE, entityClass = PrcAwbAdditionalFee.class, idExpr = "#id")
    @DeleteMapping("/additional-fees/{id}")
    public R<Void> deleteAdditionalFee(@PathVariable @Positive Long id) {
        service.deleteAdditionalFee(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:adjust:list')")
    @GetMapping("/adjust-thresholds")
    public R<List<PrcAdjustThreshold>> listAdjustThresholds(@RequestParam(required = false) String di) {
        return R.ok(service.listAdjustThresholds(di));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "航线调整阈值", operType = OperType.CREATE, entityClass = PrcAdjustThreshold.class, idExpr = "#result.data.id")
    @PostMapping("/adjust-thresholds")
    public R<PrcAdjustThreshold> createAdjustThreshold(@Valid @RequestBody PricingSpecialDtos.AdjustThresholdSaveRequest req) {
        return R.ok(service.saveAdjustThreshold(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:adjust:write')")
    @OperLog(module = "航线调整阈值", operType = OperType.DELETE, entityClass = PrcAdjustThreshold.class, idExpr = "#id")
    @DeleteMapping("/adjust-thresholds/{id}")
    public R<Void> deleteAdjustThreshold(@PathVariable @Positive Long id) {
        service.deleteAdjustThreshold(id);
        return R.ok();
    }

    // ==================== 5. 销售指导价与自动生成 ====================

    @PreAuthorize("hasAuthority('pricing:guide:list')")
    @GetMapping("/guide-rates")
    public R<PageResult<PrcGuideRate>> pageGuideRates(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String di,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String dest,
            @RequestParam(required = false) String status) {
        return R.ok(service.pageGuideRates(pageNum, pageSize, di, origin, dest, status));
    }

    @PreAuthorize("hasAuthority('pricing:guide:write')")
    @OperLog(module = "销售指导价", operType = OperType.CREATE, entityClass = PrcGuideRate.class, idExpr = "#result.data.id")
    @PostMapping("/guide-rates")
    public R<PrcGuideRate> createGuideRate(@Valid @RequestBody PricingSpecialDtos.GuideRateSaveRequest req) {
        return R.ok(service.saveGuideRate(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:guide:write')")
    @OperLog(module = "销售指导价", operType = OperType.DELETE, entityClass = PrcGuideRate.class, idExpr = "#id")
    @DeleteMapping("/guide-rates/{id}")
    public R<Void> deleteGuideRate(@PathVariable @Positive Long id) {
        service.deleteGuideRate(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:guide:list')")
    @GetMapping("/guide-configs")
    public R<List<PrcGuideGenConfig>> listGuideConfigs() {
        return R.ok(service.listGuideGenConfigs());
    }

    @PreAuthorize("hasAuthority('pricing:guide:write')")
    @OperLog(module = "指导价生成配置", operType = OperType.CREATE, entityClass = PrcGuideGenConfig.class, idExpr = "#result.data.id")
    @PostMapping("/guide-configs")
    public R<PrcGuideGenConfig> createGuideConfig(@Valid @RequestBody PricingSpecialDtos.GuideGenConfigSaveRequest req) {
        return R.ok(service.saveGuideGenConfig(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:guide:write')")
    @OperLog(module = "销售指导价", operType = OperType.UPDATE)
    @PostMapping("/guide-rates/generate")
    public R<PricingSpecialDtos.GuideGenerateSummary> triggerGuideGenerate(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate effectiveDate) {
        return R.ok(service.generateGuideRates(effectiveDate));
    }

    // ==================== 6. 4 类算价规则配置 ====================

    @PreAuthorize("hasAuthority('pricing:rule:list')")
    @GetMapping("/rules/match-priority")
    public R<List<PrcRuleMatchPriority>> listMatchPriorities(@RequestParam(required = false) String di) {
        return R.ok(service.listMatchPriorities(di));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @OperLog(module = "算价优先级规则", operType = OperType.CREATE, entityClass = PrcRuleMatchPriority.class, idExpr = "#result.data.id")
    @PostMapping("/rules/match-priority")
    public R<PrcRuleMatchPriority> createMatchPriority(@Valid @RequestBody PricingSpecialDtos.RuleMatchPrioritySaveRequest req) {
        return R.ok(service.saveMatchPriority(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @OperLog(module = "算价优先级规则", operType = OperType.UPDATE, entityClass = PrcRuleMatchPriority.class, idExpr = "#id")
    @PutMapping("/rules/match-priority/{id}")
    public R<PrcRuleMatchPriority> updateMatchPriority(@PathVariable @Positive Long id,
                                                       @Valid @RequestBody PricingSpecialDtos.RuleMatchPrioritySaveRequest req) {
        return R.ok(service.saveMatchPriority(id, req));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @DeleteMapping("/rules/match-priority/{id}")
    public R<Void> deleteMatchPriority(@PathVariable @Positive Long id) {
        service.deleteMatchPriority(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:rule:list')")
    @GetMapping("/rules/bottom-match")
    public R<List<PrcRuleBottomMatch>> listBottomMatches(@RequestParam(required = false) String di) {
        return R.ok(service.listBottomMatches(di));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @PostMapping("/rules/bottom-match")
    public R<PrcRuleBottomMatch> createBottomMatch(@Valid @RequestBody PricingSpecialDtos.RuleBottomMatchSaveRequest req) {
        return R.ok(service.saveBottomMatch(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @DeleteMapping("/rules/bottom-match/{id}")
    public R<Void> deleteBottomMatch(@PathVariable @Positive Long id) {
        service.deleteBottomMatch(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:rule:list')")
    @GetMapping("/rules/tact-extra")
    public R<List<PrcRuleTactExtra>> listTactExtraRules(@RequestParam(required = false) String di) {
        return R.ok(service.listTactExtraRules(di));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @PostMapping("/rules/tact-extra")
    public R<PrcRuleTactExtra> createTactExtraRule(@Valid @RequestBody PricingSpecialDtos.RuleTactExtraSaveRequest req) {
        return R.ok(service.saveTactExtraRule(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @DeleteMapping("/rules/tact-extra/{id}")
    public R<Void> deleteTactExtraRule(@PathVariable @Positive Long id) {
        service.deleteTactExtraRule(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:rule:list')")
    @GetMapping("/rules/linkage")
    public R<List<PrcRuleLinkage>> listLinkageRules(@RequestParam(required = false) String di) {
        return R.ok(service.listLinkageRules(di));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @PostMapping("/rules/linkage")
    public R<PrcRuleLinkage> createLinkageRule(@Valid @RequestBody PricingSpecialDtos.RuleLinkageSaveRequest req) {
        return R.ok(service.saveLinkageRule(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:rule:write')")
    @DeleteMapping("/rules/linkage/{id}")
    public R<Void> deleteLinkageRule(@PathVariable @Positive Long id) {
        service.deleteLinkageRule(id);
        return R.ok();
    }
}
