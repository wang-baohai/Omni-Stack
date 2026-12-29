package com.omni.booking.client;

import com.omni.common.core.result.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 运力与航班服务（omni-flight）跨服务内部客户端。
 *
 * @author Omni-Stack Team
 */
@FeignClient(name = "omni-flight", contextId = "bookingFlightInternalClient",
        configuration = BookingInternalFeignConfig.class)
public interface FlightInternalClient {

    @GetMapping("/api/internal/flight/dynamics/date-range")
    R<List<InternalServiceContracts.DynamicLegDTO>> listDynamicsByDateRange(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("startDate") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(value = "depAirportCode", required = false) String depAirportCode,
            @RequestParam(value = "arrAirportCode", required = false) String arrAirportCode,
            @RequestParam(value = "excludeCancel", defaultValue = "true") boolean excludeCancel);

    @GetMapping("/api/internal/flight/dynamics/by-key")
    R<InternalServiceContracts.DynamicLegDTO> getDynamicByKey(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("carrierCode") String carrierCode,
            @RequestParam("flightNo") String flightNo,
            @RequestParam("flightDate") @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam("depAirportCode") String depAirportCode,
            @RequestParam("arrAirportCode") String arrAirportCode);

    @GetMapping("/api/internal/flight/dynamics/{legId}")
    R<InternalServiceContracts.DynamicLegDTO> getDynamicById(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("legId") Long legId);

    @PostMapping("/api/internal/flight/dynamics/active-rfs")
    R<List<InternalServiceContracts.DynamicLegDTO>> listActiveRfs(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.ActiveRfsQuery request);

    @GetMapping("/api/internal/flight/payloads/resolve")
    R<InternalServiceContracts.PayloadResolveDTO> resolvePayload(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("dynamicLegId") Long dynamicLegId);

    @GetMapping("/api/internal/flight/airports/{code}")
    R<InternalServiceContracts.AirportDTO> getAirportByCode(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("code") String code);

    @PostMapping("/api/internal/flight/airports/batch")
    R<Map<String, InternalServiceContracts.AirportDTO>> batchGetAirports(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.AirportBatchQuery request);

    @GetMapping("/api/internal/flight/rfs-routes/match")
    R<InternalServiceContracts.RfsRouteDTO> matchRfsRoute(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @RequestParam("depAirportCode") String depAirportCode,
            @RequestParam("arrAirportCode") String arrAirportCode,
            @RequestParam(value = "flightDate", required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate);

    @PostMapping("/api/internal/flight/transit/validate")
    R<InternalServiceContracts.TransitValidateResult> validateTransit(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestBody InternalServiceContracts.TransitValidateRequest request);

    @GetMapping("/api/internal/flight/actypes/{actypeCode}/constraints")
    R<InternalServiceContracts.ActypeConstraintsDTO> getActypeConstraints(
            @RequestHeader("X-Tenant-Id") Long headerTenantId,
            @RequestParam("tenantId") Long tenantId,
            @PathVariable("actypeCode") String actypeCode);
}
