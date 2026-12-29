package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingQuotaEnhancedDtos;
import com.omni.pricing.entity.PrcPenaltyRecord;
import com.omni.pricing.entity.PrcPenaltyRule;
import com.omni.pricing.entity.PrcQuotaAdjust;
import com.omni.pricing.entity.PrcQuotaAwbDetail;
import com.omni.pricing.entity.PrcQuotaPeriodItem;
import com.omni.pricing.entity.PrcQuotaRelief;
import com.omni.pricing.service.QuotaAssessmentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 考核量增强（多周期三口径/运单明细/三类调整池/空舱违约金/EQ合并导出）控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/quota-assessment")
@RequiredArgsConstructor
public class QuotaAssessmentController {

    private final QuotaAssessmentService service;

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/periods")
    public R<List<PrcQuotaPeriodItem>> listPeriods(@RequestParam(required = false) Long quotaId) {
        return R.ok(service.listPeriodItems(quotaId));
    }

    @PreAuthorize("hasAuthority('pricing:quota:write')")
    @PostMapping("/periods")
    public R<PrcQuotaPeriodItem> createPeriod(@Valid @RequestBody PricingQuotaEnhancedDtos.PeriodItemSaveRequest req) {
        return R.ok(service.savePeriodItem(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/awb-details")
    public R<List<PrcQuotaAwbDetail>> listAwbDetails(@RequestParam(required = false) Long quotaId,
                                                     @RequestParam(required = false) String fltId) {
        return R.ok(service.listAwbDetails(quotaId, fltId));
    }

    @PreAuthorize("hasAuthority('pricing:quota:write')")
    @PostMapping("/awb-details")
    public R<PrcQuotaAwbDetail> recordAwbUsage(@Valid @RequestBody PricingQuotaEnhancedDtos.QuotaAwbUsageInput input) {
        return R.ok(service.recordAwbUsage(input));
    }

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/adjusts")
    public R<List<PrcQuotaAdjust>> listAdjusts(@RequestParam(required = false) Long quotaId) {
        return R.ok(service.listAdjusts(quotaId));
    }

    @PreAuthorize("hasAuthority('pricing:quota:relief')")
    @OperLog(module = "考核量动态调整", operType = OperType.CREATE, entityClass = PrcQuotaAdjust.class, idExpr = "#result.data.id")
    @PostMapping("/adjusts")
    public R<PrcQuotaAdjust> applyAdjust(@Valid @RequestBody PricingQuotaEnhancedDtos.QuotaAdjustRequest req) {
        return R.ok(service.applyAdjust(req));
    }

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/reliefs")
    public R<PageResult<PrcQuotaRelief>> pageReliefs(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String reliefType,
            @RequestParam(required = false) String status) {
        return R.ok(service.pageReliefs(pageNum, pageSize, reliefType, status));
    }

    @PreAuthorize("hasAuthority('pricing:quota:relief')")
    @OperLog(module = "考核量三调整池", operType = OperType.CREATE, entityClass = PrcQuotaRelief.class, idExpr = "#result.data.id")
    @PostMapping("/reliefs")
    public R<PrcQuotaRelief> createRelief(@Valid @RequestBody PricingQuotaEnhancedDtos.QuotaReliefSaveRequest req) {
        return R.ok(service.createRelief(req));
    }

    @PreAuthorize("hasAuthority('pricing:quota:relief')")
    @OperLog(module = "考核量三调整池", operType = OperType.UPDATE)
    @PostMapping("/reliefs/batch-action")
    public R<List<PrcQuotaRelief>> batchActionReliefs(
            @Valid @RequestBody PricingQuotaEnhancedDtos.ReliefBatchActionRequest req) {
        return R.ok(service.batchActionReliefs(req));
    }

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/penalty-rules")
    public R<List<PrcPenaltyRule>> listPenaltyRules() {
        return R.ok(service.listPenaltyRules());
    }

    @PreAuthorize("hasAuthority('pricing:quota:penalty')")
    @PostMapping("/penalty-rules")
    public R<PrcPenaltyRule> createPenaltyRule(@Valid @RequestBody PricingQuotaEnhancedDtos.PenaltyRuleSaveRequest req) {
        return R.ok(service.savePenaltyRule(null, req));
    }

    @PreAuthorize("hasAuthority('pricing:quota:penalty')")
    @DeleteMapping("/penalty-rules/{id}")
    public R<Void> deletePenaltyRule(@PathVariable @Positive Long id) {
        service.deletePenaltyRule(id);
        return R.ok();
    }

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/penalty-records")
    public R<PageResult<PrcPenaltyRecord>> pagePenaltyRecords(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String batchNo,
            @RequestParam(required = false) String status) {
        return R.ok(service.pagePenaltyRecords(pageNum, pageSize, batchNo, status));
    }

    @PreAuthorize("hasAuthority('pricing:quota:penalty')")
    @OperLog(module = "空舱违约金生成", operType = OperType.CREATE)
    @PostMapping("/penalty-records/generate")
    public R<List<PrcPenaltyRecord>> generatePenaltyBills(
            @Valid @RequestBody PricingQuotaEnhancedDtos.PenaltyGenerateRequest req) {
        return R.ok(service.generatePenaltyBills(req));
    }

    @PreAuthorize("hasAuthority('pricing:quota:list')")
    @GetMapping("/eq/rows")
    public R<List<PricingQuotaEnhancedDtos.EqMergedRowVO>> queryEqRows(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String policyType) {
        return R.ok(service.queryEqMergedRows(startDate, endDate, policyType));
    }

    @PreAuthorize("hasAuthority('pricing:quota:penalty')")
    @GetMapping("/eq/export")
    public ResponseEntity<byte[]> exportEqCsv(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false) String policyType) {
        byte[] bytes = service.exportEqCsv(startDate, endDate, policyType);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=utf-8"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("eq-merged-list-" + LocalDate.now() + ".csv", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(bytes);
    }
}
