package com.omni.pricing.controller;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.pricing.dto.PricingCalcV2Dtos;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.security.PricingSystemScope;
import com.omni.pricing.service.AgreementQuotaService;
import com.omni.pricing.service.AwbStockService;
import com.omni.pricing.service.PrcFlightCostService;
import com.omni.pricing.service.PrcProductService;
import com.omni.pricing.service.PrcSalesPolicyService;
import com.omni.pricing.service.RateCalculationEngineV2;
import com.omni.pricing.service.RateCalculationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 运价与产品服务内部契约控制器（7 个内部端点）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/internal/pricing")
@RequiredArgsConstructor
@PreAuthorize("hasRole('INTERNAL_SERVICE')")
public class InternalPricingController {

    private final PrcProductService productService;
    private final PrcSalesPolicyService salesPolicyService;
    private final RateCalculationService rateCalculationService;
    private final ObjectProvider<RateCalculationEngineV2> rateCalculationEngineV2Provider;
    private final AwbStockService awbStockService;
    private final AgreementQuotaService agreementQuotaService;
    private final PrcFlightCostService flightCostService;

    /** 1. 校验产品准入 */
    @PostMapping("/products/validate")
    public R<PricingDtos.ProductValidateResult> validateProduct(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody PricingDtos.ProductValidateRequest request) {
        requireSameTenant(headerTenantId, request.getTenantId());
        return R.ok(PricingSystemScope.runAsTenant(request.getTenantId(),
                () -> productService.validateProduct(request)));
    }

    /** 2. 按 112 / SPA 分组查询基础销售政策 */
    @GetMapping("/sales-policies/base")
    public R<Map<String, List<PricingDtos.SalesPolicyVO>>> listBasePolicies(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(PricingSystemScope.runAsTenant(tenantId, salesPolicyService::listBasePoliciesGrouped));
    }

    /** 3. 匹配可售销售政策代码列表 */
    @PostMapping("/sales-policies/match")
    public R<List<String>> matchSalesPolicies(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody PricingDtos.SalesPolicyMatchQuery query) {
        requireSameTenant(headerTenantId, query.getTenantId());
        return R.ok(PricingSystemScope.runAsTenant(query.getTenantId(),
                () -> rateCalculationService.matchSalesPolicies(query)));
    }

    /** 4. 阶梯运价匹配与多航段分摊试算（优先走引擎 v2 透传杂费/佣金/追踪号，向后 100% 兼容 v1 字段） */
    @PostMapping("/rates/calc")
    public R<PricingDtos.RateCalcResult> calculateRate(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody PricingDtos.RateCalcQuery query) {
        requireSameTenant(headerTenantId, query.getTenantId());
        return R.ok(PricingSystemScope.runAsTenant(query.getTenantId(), () -> {
            RateCalculationEngineV2 v2 = rateCalculationEngineV2Provider != null
                    ? rateCalculationEngineV2Provider.getIfAvailable() : null;
            if (v2 == null) {
                return rateCalculationService.calculateRate(query);
            }
            PricingCalcV2Dtos.RateCalcV2Request v2Req = new PricingCalcV2Dtos.RateCalcV2Request();
            v2Req.setDi(query.getDi());
            v2Req.setOrigin(query.getOrigin());
            v2Req.setDest(query.getDest());
            v2Req.setSalesPolicyCode(query.getSalesPolicyCode());
            v2Req.setAgentSixCode(query.getAgentSixCode());
            v2Req.setVipCode(query.getVipCode());
            v2Req.setProductCode(query.getProductCode());
            v2Req.setCargoCode(query.getCommodityCode());
            v2Req.setSplCodes(query.getSplCode());
            v2Req.setFlightDate(query.getFlightDate());
            v2Req.setGrossWeight(query.getGrossWeight());
            v2Req.setVolume(query.getVolume());
            v2Req.setChargeWeight(query.getChargeWeight());
            v2Req.setAddUpWeight(query.getAddUpWeight());
            if (query.getSegments() != null) {
                v2Req.setSegments(query.getSegments().stream().map(s -> {
                    PricingCalcV2Dtos.LegInput leg = new PricingCalcV2Dtos.LegInput();
                    leg.setSegmentId(s.getSegmentId());
                    leg.setDepAirportCode(s.getDepAirportCode());
                    leg.setArrAirportCode(s.getArrAirportCode());
                    leg.setDistanceWeight(s.getDistanceWeight());
                    return leg;
                }).toList());
            }
            PricingCalcV2Dtos.RateCalcV2Result v2Res = v2.calculate(v2Req);
            return new PricingDtos.RateCalcResult(
                    v2Res.hasValidRate(),
                    v2Res.matchedAgreementNo(),
                    v2Res.salesPolicyCode(),
                    v2Res.weightBreakCode(),
                    v2Res.billableWeight(),
                    v2Res.unitPrice(),
                    v2Res.totalCharge(),
                    v2Res.sourceCurrency(),
                    v2Res.costSegmentInfos(),
                    v2Res.message(),
                    v2Res.matchedRateType(),
                    v2Res.freightCharge(),
                    v2Res.extraTotal(),
                    v2Res.extraCharges(),
                    v2Res.commissionAmount(),
                    v2Res.exchangeRate(),
                    v2Res.traceId(),
                    v2Res.faceChargeAdjusted());
        }));
    }

    /** 5. 校验 112 运单票证 Mod7 与号段归属 */
    @PostMapping("/awb-stocks/validate")
    public R<PricingDtos.AwbValidateResult> validateAwb(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody PricingDtos.AwbValidateRequest request) {
        requireSameTenant(headerTenantId, request.getTenantId());
        return R.ok(PricingSystemScope.runAsTenant(request.getTenantId(),
                () -> awbStockService.validateAwb(request)));
    }

    /** 6. 查询匹配协议考核量（周期与日内限额） */
    @PostMapping("/agreement-quotas/check")
    public R<List<PricingDtos.AgreementQuotaVO>> checkAgreementQuotas(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @Valid @RequestBody PricingDtos.AgreementQuotaCheckQuery query) {
        requireSameTenant(headerTenantId, query.getTenantId());
        return R.ok(PricingSystemScope.runAsTenant(query.getTenantId(),
                () -> agreementQuotaService.checkAgreementQuotas(query)));
    }

    /** 7. 查询航班变动成本 */
    @GetMapping("/flight-costs/query")
    public R<PricingDtos.FlightCostVO> queryFlightCost(
            @RequestHeader("X-Tenant-Id") @Positive Long headerTenantId,
            @RequestParam @Positive Long tenantId,
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @NotNull @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam @NotBlank String depAirportCode) {
        requireSameTenant(headerTenantId, tenantId);
        return R.ok(PricingSystemScope.runAsTenant(tenantId,
                () -> flightCostService.queryCost(carrierCode, flightNo, flightDate, depAirportCode)));
    }

    private void requireSameTenant(Long headerTenantId, Long paramTenantId) {
        if (headerTenantId == null || !headerTenantId.equals(paramTenantId)) {
            throw new BusinessException(403, "内部调用租户上下文不一致");
        }
    }
}
