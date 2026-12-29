package com.omni.booking.client;

import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 产品与运价服务（omni-pricing）跨服务内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-pricing", contextId = "bookingPricingInternalClient",
        configuration = BookingInternalFeignConfig.class)
public interface PricingInternalClient {

    @PostMapping("/api/internal/pricing/products/validate")
    R<InternalServiceContracts.ProductValidateResult> validateProduct(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.ProductValidateRequest request);

    @GetMapping("/api/internal/pricing/sales-policies/base")
    R<Map<String, List<InternalServiceContracts.SalesPolicyDTO>>> listBasePolicies(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId);

    @PostMapping("/api/internal/pricing/sales-policies/match")
    R<List<String>> matchSalesPolicies(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.SalesPolicyMatchQuery query);

    @PostMapping("/api/internal/pricing/rates/calc")
    R<InternalServiceContracts.RateCalcResult> calculateRate(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.RateCalcQuery query);

    @PostMapping("/api/internal/pricing/awb-stocks/validate")
    R<InternalServiceContracts.AwbValidateResult> validateAwb(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.AwbValidateRequest request);

    @PostMapping("/api/internal/pricing/agreement-quotas/check")
    R<List<InternalServiceContracts.AgreementQuotaDTO>> checkAgreementQuotas(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.AgreementQuotaCheckQuery query);

    @GetMapping("/api/internal/pricing/flight-costs/query")
    R<InternalServiceContracts.FlightCostDTO> queryFlightCost(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("carrierCode") String carrierCode,
            @RequestParam("flightNo") String flightNo,
            @RequestParam("flightDate") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam("depAirportCode") String depAirportCode);
}
