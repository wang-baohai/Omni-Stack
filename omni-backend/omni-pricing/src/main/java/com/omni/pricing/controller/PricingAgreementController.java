package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.entity.PrcAgreement;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRateTemplateL1;
import com.omni.pricing.entity.PrcRateTemplateL2;
import com.omni.pricing.service.PricingAgreementService;
import com.omni.pricing.service.RateTemplateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 二级运价模板与协议全生命周期（草稿/复制/重叠检测/精确 Diff/审批发布/删除治理）控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing")
@RequiredArgsConstructor
public class PricingAgreementController {

    private final RateTemplateService templateService;
    private final PricingAgreementService agreementService;

    // ==================== 1. 二级运价模板 ====================

    /** 查询一级/二级模板树 */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/templates/tree")
    public R<List<PricingAgreementDtos.TemplateTreeVO>> listTemplateTree(
            @RequestParam(required = false) String di,
            @RequestParam(required = false) String status) {
        return R.ok(templateService.listTemplateTree(di, status));
    }

    /** 新增一级模板 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价模板管理", operType = OperType.CREATE, entityClass = PrcRateTemplateL1.class, idExpr = "#result.data.id")
    @PostMapping("/templates/l1")
    public R<PrcRateTemplateL1> createL1(@Valid @RequestBody PricingAgreementDtos.TemplateL1SaveRequest request) {
        return R.ok(templateService.saveL1(null, request));
    }

    /** 更新一级模板 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价模板管理", operType = OperType.UPDATE, entityClass = PrcRateTemplateL1.class, idExpr = "#id")
    @PutMapping("/templates/l1/{id}")
    public R<PrcRateTemplateL1> updateL1(@PathVariable @Positive Long id,
                                         @Valid @RequestBody PricingAgreementDtos.TemplateL1SaveRequest request) {
        return R.ok(templateService.saveL1(id, request));
    }

    /** 删除一级模板 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价模板管理", operType = OperType.DELETE, entityClass = PrcRateTemplateL1.class, idExpr = "#id")
    @DeleteMapping("/templates/l1/{id}")
    public R<Void> deleteL1(@PathVariable @Positive Long id) {
        templateService.deleteL1(id);
        return R.ok();
    }

    /** 新增二级计价模板 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价模板管理", operType = OperType.CREATE, entityClass = PrcRateTemplateL2.class, idExpr = "#result.data.id")
    @PostMapping("/templates/l2")
    public R<PrcRateTemplateL2> createL2(@Valid @RequestBody PricingAgreementDtos.TemplateL2SaveRequest request) {
        return R.ok(templateService.saveL2(null, request));
    }

    /** 更新二级计价模板 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价模板管理", operType = OperType.UPDATE, entityClass = PrcRateTemplateL2.class, idExpr = "#id")
    @PutMapping("/templates/l2/{id}")
    public R<PrcRateTemplateL2> updateL2(@PathVariable @Positive Long id,
                                         @Valid @RequestBody PricingAgreementDtos.TemplateL2SaveRequest request) {
        return R.ok(templateService.saveL2(id, request));
    }

    /** 删除二级计价模板 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价模板管理", operType = OperType.DELETE, entityClass = PrcRateTemplateL2.class, idExpr = "#id")
    @DeleteMapping("/templates/l2/{id}")
    public R<Void> deleteL2(@PathVariable @Positive Long id) {
        templateService.deleteL2(id);
        return R.ok();
    }

    // ==================== 2. 运价协议草稿、Diff、审批发布与删除治理 ====================

    /** 分页查询运价协议 */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/agreements")
    public R<PageResult<PrcAgreement>> pageAgreements(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String pricingMeth,
            @RequestParam(required = false) String salesPolicyCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return R.ok(agreementService.pageAgreements(pageNum, pageSize, pricingMeth, salesPolicyCode, status, keyword));
    }

    /** 获取协议完整详情 */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/agreements/{id}")
    public R<PricingAgreementDtos.AgreementDetailVO> getAgreement(@PathVariable @Positive Long id) {
        return R.ok(agreementService.getAgreementDetail(id));
    }

    /** 新建协议草稿 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价协议管理", operType = OperType.CREATE, entityClass = PrcAgreement.class, idExpr = "#result.data.id")
    @PostMapping("/agreements")
    public R<PricingAgreementDtos.AgreementDetailVO> createAgreement(
            @Valid @RequestBody PricingAgreementDtos.AgreementSaveRequest request) {
        return R.ok(agreementService.saveDraft(null, request));
    }

    /** 更新协议草稿 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价协议管理", operType = OperType.UPDATE, entityClass = PrcAgreement.class, idExpr = "#id")
    @PutMapping("/agreements/{id}")
    public R<PricingAgreementDtos.AgreementDetailVO> updateAgreement(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PricingAgreementDtos.AgreementSaveRequest request) {
        return R.ok(agreementService.saveDraft(id, request));
    }

    /** 复制既有协议生成新版本草稿 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价协议管理", operType = OperType.CREATE, entityClass = PrcAgreement.class, idExpr = "#result.data.id")
    @PostMapping("/agreements/{id}/copy")
    public R<PricingAgreementDtos.AgreementDetailVO> copyAgreement(@PathVariable @Positive Long id) {
        return R.ok(agreementService.copyAgreement(id));
    }

    /** 提交前重叠协议检测与自动截断建议 */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/agreements/{id}/overlap-check")
    public R<PricingAgreementDtos.OverlapCheckResult> checkOverlaps(@PathVariable @Positive Long id) {
        return R.ok(agreementService.checkOverlaps(id));
    }

    /** 两个协议版本的精度安全绿红 Diff */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/agreements/diff")
    public R<PricingAgreementDtos.AgreementDiffResult> diffAgreements(
            @RequestParam @Positive Long baseId,
            @RequestParam @Positive Long targetId) {
        return R.ok(agreementService.diffAgreements(baseId, targetId));
    }

    /** 未提审草稿直接删除 */
    @PreAuthorize("hasAuthority('pricing:agreement:write')")
    @OperLog(module = "运价协议管理", operType = OperType.DELETE, entityClass = PrcAgreement.class, idExpr = "#id")
    @DeleteMapping("/agreements/{id}")
    public R<Void> deleteDraft(@PathVariable @Positive Long id) {
        agreementService.deleteDraftDirectly(id);
        return R.ok();
    }

    /** 提交协议进入 omni-workflow 审批流 */
    @PreAuthorize("hasAuthority('pricing:agreement:approve')")
    @OperLog(module = "运价协议管理", operType = OperType.UPDATE, entityClass = PrcAgreement.class, idExpr = "#id")
    @PostMapping("/agreements/{id}/submit")
    public R<PricingAgreementDtos.AgreementDetailVO> submitForApproval(@PathVariable @Positive Long id) {
        return R.ok(agreementService.submitForApproval(id));
    }

    /** 已发布协议提交删除审批申请 */
    @PreAuthorize("hasAuthority('pricing:agreement:approve')")
    @OperLog(module = "运价协议管理", operType = OperType.DELETE, entityClass = PrcAgreement.class, idExpr = "#id")
    @PostMapping("/agreements/{id}/delete-request")
    public R<PricingAgreementDtos.AgreementDeleteVO> submitDeleteApproval(
            @PathVariable @Positive Long id,
            @Valid @RequestBody PricingAgreementDtos.AgreementDeleteSubmitRequest request) {
        return R.ok(agreementService.submitDeleteApproval(id, request.getReason()));
    }

    /** 查询删除审批单列表 */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/agreements/delete-requests")
    public R<List<PricingAgreementDtos.AgreementDeleteVO>> listDeleteRequests(
            @RequestParam(required = false) Long agreementId) {
        return R.ok(agreementService.listDeleteRequests(agreementId));
    }

    /** 查询已发布读模型行（便于核验与追踪下钻） */
    @PreAuthorize("hasAuthority('pricing:agreement:list')")
    @GetMapping("/agreements/{id}/published-rows")
    public R<List<PrcRatePublished>> listPublishedRows(@PathVariable @Positive Long id) {
        return R.ok(agreementService.listPublishedRows(id));
    }
}
