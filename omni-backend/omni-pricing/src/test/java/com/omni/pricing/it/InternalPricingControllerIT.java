package com.omni.pricing.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.ServicePathPolicy;
import com.omni.common.service.internal.InternalApiAuthenticationFilter;
import com.omni.pricing.controller.InternalPricingController;
import com.omni.pricing.dto.PricingDtos;
import com.omni.pricing.service.AgreementQuotaService;
import com.omni.pricing.service.AwbStockService;
import com.omni.pricing.service.PrcFlightCostService;
import com.omni.pricing.service.PrcProductService;
import com.omni.pricing.service.PrcSalesPolicyService;
import com.omni.pricing.service.RateCalculationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WP-03 运价内部契约 7 端点 MockMvc 安全与十进制字符串集成测试。
 */
@ExtendWith(MockitoExtension.class)
class InternalPricingControllerIT {

    private static final String TOKEN = "pricing-internal-secret";

    @Mock
    private PrcProductService productService;
    @Mock
    private PrcSalesPolicyService salesPolicyService;
    @Mock
    private RateCalculationService rateCalculationService;
    @Mock
    private AwbStockService awbStockService;
    @Mock
    private AgreementQuotaService agreementQuotaService;
    @Mock
    private PrcFlightCostService flightCostService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ServiceIdentityProperties props = new ServiceIdentityProperties();
        props.setName("omni-pricing");
        props.getInternalApi().setToken(TOKEN);
        InternalApiAuthenticationFilter filter = new InternalApiAuthenticationFilter(
                props, new ServicePathPolicy(props), new ObjectMapper());
        InternalPricingController controller = new InternalPricingController(
                productService, salesPolicyService, rateCalculationService, null,
                awbStockService, agreementQuotaService, flightCostService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .addFilters(filter)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void shouldRejectInvalidTokenAndTenantMismatch() throws Exception {
        mockMvc.perform(get("/api/internal/pricing/sales-policies/base")
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/internal/pricing/sales-policies/base")
                        .header("X-Internal-Token", TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void allSevenInternalEndpointsShouldReturnStandardRAndDecimalStrings() throws Exception {
        when(productService.validateProduct(any()))
                .thenReturn(new PricingDtos.ProductValidateResult(true, "GEN", "产品准入校验通过"));
        when(salesPolicyService.listBasePoliciesGrouped())
                .thenReturn(Map.of("112", List.of(), "SPA", List.of()));
        when(rateCalculationService.matchSalesPolicies(any()))
                .thenReturn(List.of("CONTRACT", "STD_112"));
        when(rateCalculationService.calculateRate(any()))
                .thenReturn(new PricingDtos.RateCalcResult(
                        true, "TF-PVG-LAX-Q300", "STD_112", "Q300",
                        "500.000", "28.5000", "14250.0000", "CNY", List.of(), "运价试算成功"));
        when(awbStockService.validateAwb(any()))
                .thenReturn(new PricingDtos.AwbValidateResult(true, "112", "10000010", "AGT001", "通过"));
        when(agreementQuotaService.checkAgreementQuotas(any()))
                .thenReturn(List.of(new PricingDtos.AgreementQuotaVO(
                        1L, "AGM-01", "AGT001", "CONTRACT", "WHOLEMON", "03",
                        "50000.000", "0.000", "50000.000", "5000.000", "0.000", "5000.000")));
        when(flightCostService.queryCost("CK", "221", LocalDate.of(2026, 6, 1), "PVG"))
                .thenReturn(new PricingDtos.FlightCostVO(
                        1L, "CK", "221", LocalDate.of(2026, 6, 1), "PVG", "B77F",
                        "12.5", "10.0000", "2.5000"));

        mockMvc.perform(post("/api/internal/pricing/products/validate")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"productCode\":\"GEN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true));

        mockMvc.perform(get("/api/internal/pricing/sales-policies/base")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .param("tenantId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.112").isArray());

        mockMvc.perform(post("/api/internal/pricing/sales-policies/match")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"origin\":\"PVG\",\"dest\":\"LAX\",\"di\":\"I\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value("CONTRACT"));

        mockMvc.perform(post("/api/internal/pricing/rates/calc")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"origin\":\"PVG\",\"dest\":\"LAX\",\"di\":\"I\",\"grossWeight\":\"500.000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCharge").value("14250.0000"));

        mockMvc.perform(post("/api/internal/pricing/awb-stocks/validate")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"awbPrefix\":\"112\",\"awbNo\":\"10000010\",\"agentSixCode\":\"AGT001\",\"di\":\"I\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true));

        mockMvc.perform(post("/api/internal/pricing/agreement-quotas/check")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"agentSixCode\":\"AGT001\",\"salesPolicyCode\":\"CONTRACT\",\"origin\":\"PVG\",\"dest\":\"LAX\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].remainingPeriodWeight").value("50000.000"));

        mockMvc.perform(get("/api/internal/pricing/flight-costs/query")
                        .header("X-Internal-Token", TOKEN).header("X-Tenant-Id", "1")
                        .param("tenantId", "1").param("carrierCode", "CK").param("flightNo", "221")
                        .param("flightDate", "2026-06-01").param("depAirportCode", "PVG"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chargeSubtotalDisplay").value("12.5"));
    }
}
