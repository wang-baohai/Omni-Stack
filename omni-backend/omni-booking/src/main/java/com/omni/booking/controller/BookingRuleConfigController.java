package com.omni.booking.controller;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgApproveRule;
import com.omni.booking.entity.BkgAutoConfirmRule;
import com.omni.booking.entity.BkgCharterCabin;
import com.omni.booking.entity.BkgConfigFlag;
import com.omni.booking.entity.BkgEmbargoRule;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.BookingRuleService;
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
 * 订舱运行开关、禁运、包舱、自动批复规则与航站批舱细则控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/rules")
@RequiredArgsConstructor
public class BookingRuleConfigController {

    private final BookingConfigFlagService configFlagService;
    private final BookingRuleService ruleService;

    /** 查询全部运行控制开关 */
    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/flags")
    public R<List<BkgConfigFlag>> listFlags() {
        return R.ok(configFlagService.listFlags());
    }

    /** 切换运行控制开关（同步失效 Redis 缓存） */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱业务开关", operType = OperType.UPDATE, entityClass = BkgConfigFlag.class, idExpr = "#result.data.id")
    @PutMapping("/flags")
    public R<BkgConfigFlag> toggleFlag(@Valid @RequestBody BookingSpaceDtos.ConfigFlagToggleRequest request) {
        return R.ok(configFlagService.toggleFlag(request));
    }

    /** 查询禁运规则列表 */
    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/embargoes")
    public R<List<BkgEmbargoRule>> listEmbargoes() {
        return R.ok(ruleService.listEmbargoRules());
    }

    /** 新增禁运规则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱禁运规则", operType = OperType.CREATE, entityClass = BkgEmbargoRule.class, idExpr = "#result.data.id")
    @PostMapping("/embargoes")
    public R<BkgEmbargoRule> createEmbargo(@Valid @RequestBody BookingSpaceDtos.EmbargoRuleSaveRequest request) {
        return R.ok(ruleService.saveEmbargoRule(null, request));
    }

    /** 更新禁运规则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱禁运规则", operType = OperType.UPDATE, entityClass = BkgEmbargoRule.class, idExpr = "#id")
    @PutMapping("/embargoes/{id}")
    public R<BkgEmbargoRule> updateEmbargo(@PathVariable @Positive Long id,
                                           @Valid @RequestBody BookingSpaceDtos.EmbargoRuleSaveRequest request) {
        return R.ok(ruleService.saveEmbargoRule(id, request));
    }

    /** 删除禁运规则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱禁运规则", operType = OperType.DELETE, entityClass = BkgEmbargoRule.class, idExpr = "#id")
    @DeleteMapping("/embargoes/{id}")
    public R<Void> deleteEmbargo(@PathVariable @Positive Long id) {
        ruleService.deleteEmbargoRule(id);
        return R.ok();
    }

    /** 查询包舱航班列表 */
    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/charter-cabins")
    public R<List<BkgCharterCabin>> listCharterCabins() {
        return R.ok(ruleService.listCharterCabins());
    }

    /** 新增包舱配置 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱包舱配置", operType = OperType.CREATE, entityClass = BkgCharterCabin.class, idExpr = "#result.data.id")
    @PostMapping("/charter-cabins")
    public R<BkgCharterCabin> createCharterCabin(@Valid @RequestBody BookingSpaceDtos.CharterCabinSaveRequest request) {
        return R.ok(ruleService.saveCharterCabin(null, request));
    }

    /** 更新包舱配置 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱包舱配置", operType = OperType.UPDATE, entityClass = BkgCharterCabin.class, idExpr = "#id")
    @PutMapping("/charter-cabins/{id}")
    public R<BkgCharterCabin> updateCharterCabin(@PathVariable @Positive Long id,
                                                 @Valid @RequestBody BookingSpaceDtos.CharterCabinSaveRequest request) {
        return R.ok(ruleService.saveCharterCabin(id, request));
    }

    /** 删除包舱配置 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "订舱包舱配置", operType = OperType.DELETE, entityClass = BkgCharterCabin.class, idExpr = "#id")
    @DeleteMapping("/charter-cabins/{id}")
    public R<Void> deleteCharterCabin(@PathVariable @Positive Long id) {
        ruleService.deleteCharterCabin(id);
        return R.ok();
    }

    /** 查询自动批复规则 */
    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/approve-rules")
    public R<List<BkgApproveRule>> listApproveRules() {
        return R.ok(ruleService.listApproveRules());
    }

    /** 新增自动批复规则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "自动批复规则", operType = OperType.CREATE, entityClass = BkgApproveRule.class, idExpr = "#result.data.id")
    @PostMapping("/approve-rules")
    public R<BkgApproveRule> createApproveRule(@Valid @RequestBody BookingSpaceDtos.ApproveRuleSaveRequest request) {
        return R.ok(ruleService.saveApproveRule(null, request));
    }

    /** 更新自动批复规则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "自动批复规则", operType = OperType.UPDATE, entityClass = BkgApproveRule.class, idExpr = "#id")
    @PutMapping("/approve-rules/{id}")
    public R<BkgApproveRule> updateApproveRule(@PathVariable @Positive Long id,
                                               @Valid @RequestBody BookingSpaceDtos.ApproveRuleSaveRequest request) {
        return R.ok(ruleService.saveApproveRule(id, request));
    }

    /** 删除自动批复规则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "自动批复规则", operType = OperType.DELETE, entityClass = BkgApproveRule.class, idExpr = "#id")
    @DeleteMapping("/approve-rules/{id}")
    public R<Void> deleteApproveRule(@PathVariable @Positive Long id) {
        ruleService.deleteApproveRule(id);
        return R.ok();
    }

    /** 查询航站自动批舱细则 */
    @PreAuthorize("hasAuthority('booking:rule:list')")
    @GetMapping("/auto-confirm-rules")
    public R<List<BkgAutoConfirmRule>> listAutoConfirmRules() {
        return R.ok(ruleService.listAutoConfirmRules());
    }

    /** 新增航站自动批舱细则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航站自动批舱细则", operType = OperType.CREATE, entityClass = BkgAutoConfirmRule.class, idExpr = "#result.data.id")
    @PostMapping("/auto-confirm-rules")
    public R<BkgAutoConfirmRule> createAutoConfirmRule(@Valid @RequestBody BookingSpaceDtos.AutoConfirmRuleSaveRequest request) {
        return R.ok(ruleService.saveAutoConfirmRule(null, request));
    }

    /** 更新航站自动批舱细则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航站自动批舱细则", operType = OperType.UPDATE, entityClass = BkgAutoConfirmRule.class, idExpr = "#id")
    @PutMapping("/auto-confirm-rules/{id}")
    public R<BkgAutoConfirmRule> updateAutoConfirmRule(@PathVariable @Positive Long id,
                                                       @Valid @RequestBody BookingSpaceDtos.AutoConfirmRuleSaveRequest request) {
        return R.ok(ruleService.saveAutoConfirmRule(id, request));
    }

    /** 删除航站自动批舱细则 */
    @PreAuthorize("hasAuthority('booking:rule:write')")
    @OperLog(module = "航站自动批舱细则", operType = OperType.DELETE, entityClass = BkgAutoConfirmRule.class, idExpr = "#id")
    @DeleteMapping("/auto-confirm-rules/{id}")
    public R<Void> deleteAutoConfirmRule(@PathVariable @Positive Long id) {
        ruleService.deleteAutoConfirmRule(id);
        return R.ok();
    }
}
