package com.omni.pricing.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.entity.PrcFreightCalcLog;
import com.omni.pricing.entity.PrcRateAbnormal;
import com.omni.pricing.service.FaceChargeSwitchService;
import com.omni.pricing.service.RateCalculationEngineV2;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 算价引擎 v2、国内票面价动态开关、6 页签诊断追踪与异常监控控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/pricing/calc")
@RequiredArgsConstructor
public class PricingCalcMonitorController {

    private final RateCalculationEngineV2 engineV2;
    private final FaceChargeSwitchService faceChargeSwitchService;

    /** 执行算价引擎 v2 试算 */
    @PreAuthorize("hasAuthority('pricing:calc:execute')")
    @PostMapping("/simulate-v2")
    public R<PricingCalcV2Dtos.RateCalcV2Result> simulateV2(
            @Valid @RequestBody PricingCalcV2Dtos.RateCalcV2Request request) {
        return R.ok(engineV2.calculate(request));
    }

    /** 批量/单票手工触发重算 */
    @PreAuthorize("hasAuthority('pricing:calc:execute')")
    @OperLog(module = "算价引擎v2", operType = OperType.UPDATE)
    @PostMapping("/batch-recalc")
    public R<PricingCalcV2Dtos.BatchRecalcResult> batchRecalc(
            @Valid @RequestBody PricingCalcV2Dtos.BatchRecalcRequest request) {
        return R.ok(engineV2.batchRecalculate(request));
    }

    /** 分页查询算价追踪日志 */
    @PreAuthorize("hasAuthority('pricing:calc:execute')")
    @GetMapping("/logs")
    public R<PageResult<PrcFreightCalcLog>> pageLogs(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String awbNo,
            @RequestParam(required = false) String matchedRateType,
            @RequestParam(required = false) String calcStatus) {
        return R.ok(engineV2.pageCalcLogs(pageNum, pageSize, awbNo, matchedRateType, calcStatus));
    }

    /** 按 traceId 查看 6 页签诊断明细 */
    @PreAuthorize("hasAuthority('pricing:calc:execute')")
    @GetMapping("/logs/{traceId}")
    public R<PrcFreightCalcLog> getLog(@PathVariable String traceId) {
        return R.ok(engineV2.getCalcLogByTraceId(traceId));
    }

    /** 分页查询算价异常队列 */
    @PreAuthorize("hasAuthority('pricing:calc:abnormal')")
    @GetMapping("/abnormals")
    public R<PageResult<PrcRateAbnormal>> pageAbnormals(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String abnormalType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String awbNo) {
        return R.ok(engineV2.pageAbnormals(pageNum, pageSize, abnormalType, status, awbNo));
    }

    /** 手工消除/忽略算价异常 */
    @PreAuthorize("hasAuthority('pricing:calc:abnormal')")
    @OperLog(module = "算价异常监控", operType = OperType.UPDATE, entityClass = PrcRateAbnormal.class, idExpr = "#id")
    @PostMapping("/abnormals/{id}/resolve")
    public R<PrcRateAbnormal> resolveAbnormal(@PathVariable @Positive Long id,
                                              @Valid @RequestBody PricingCalcV2Dtos.AbnormalResolveRequest request) {
        return R.ok(engineV2.resolveAbnormal(id, request));
    }

    /** 异常一键重算恢复 */
    @PreAuthorize("hasAuthority('pricing:calc:abnormal')")
    @OperLog(module = "算价异常监控", operType = OperType.UPDATE, entityClass = PrcRateAbnormal.class, idExpr = "#id")
    @PostMapping("/abnormals/{id}/recalc")
    public R<PricingCalcV2Dtos.RateCalcV2Result> recalcAbnormal(@PathVariable @Positive Long id) {
        return R.ok(engineV2.recalcAbnormal(id));
    }

    /** 查询国内票面价比较扣减动态开关状态 */
    @PreAuthorize("hasAuthority('pricing:calc:execute')")
    @GetMapping("/face-charge/status")
    public R<PricingCalcV2Dtos.FaceChargeSwitchVO> faceChargeStatus() {
        return R.ok(faceChargeSwitchService.getStatus());
    }

    /** 开启国内票面价比较扣减开关 */
    @PreAuthorize("hasAuthority('pricing:calc:switch')")
    @OperLog(module = "国内票面价开关", operType = OperType.UPDATE)
    @PostMapping("/face-charge/enable")
    public R<PricingCalcV2Dtos.FaceChargeSwitchVO> enableFaceCharge() {
        return R.ok(faceChargeSwitchService.enable());
    }

    /** 关闭国内票面价比较扣减开关 */
    @PreAuthorize("hasAuthority('pricing:calc:switch')")
    @OperLog(module = "国内票面价开关", operType = OperType.UPDATE)
    @PostMapping("/face-charge/disable")
    public R<PricingCalcV2Dtos.FaceChargeSwitchVO> disableFaceCharge() {
        return R.ok(faceChargeSwitchService.disable());
    }

    /** 翻转国内票面价比较扣减开关 */
    @PreAuthorize("hasAuthority('pricing:calc:switch')")
    @OperLog(module = "国内票面价开关", operType = OperType.UPDATE)
    @PostMapping("/face-charge/toggle")
    public R<PricingCalcV2Dtos.FaceChargeSwitchVO> toggleFaceCharge() {
        return R.ok(faceChargeSwitchService.toggle());
    }
}
