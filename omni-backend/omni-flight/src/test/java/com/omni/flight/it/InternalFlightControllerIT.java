package com.omni.flight.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.ServicePathPolicy;
import com.omni.common.service.internal.InternalApiAuthenticationFilter;
import com.omni.flight.controller.InternalFlightController;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.service.FlightActypeService;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightDynamicService;
import com.omni.flight.service.FlightPayloadService;
import com.omni.flight.service.FlightRfsRouteService;
import com.omni.flight.service.FlightTransitRuleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WP-02 内部契约控制器安全与契约 MockMvc 集成测试。
 */
@ExtendWith(MockitoExtension.class)
class InternalFlightControllerIT {

    private static final String INTERNAL_TOKEN = "test-internal-secret-token";

    @Mock
    private FlightDynamicService dynamicService;
    @Mock
    private FlightPayloadService payloadService;
    @Mock
    private FlightAirportService airportService;
    @Mock
    private FlightRfsRouteService rfsRouteService;
    @Mock
    private FlightTransitRuleService transitRuleService;
    @Mock
    private FlightActypeService actypeService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ServiceIdentityProperties props = new ServiceIdentityProperties();
        props.setName("omni-flight");
        props.getInternalApi().setToken(INTERNAL_TOKEN);
        InternalApiAuthenticationFilter filter = new InternalApiAuthenticationFilter(
                props, new ServicePathPolicy(props), new ObjectMapper());

        InternalFlightController controller = new InternalFlightController(
                dynamicService, payloadService, airportService, rfsRouteService, transitRuleService, actypeService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .addFilters(filter)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void missingOrWrongInternalTokenShouldReturn401() throws Exception {
        mockMvc.perform(get("/api/internal/flight/airports/PVG")
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        mockMvc.perform(get("/api/internal/flight/airports/PVG")
                        .header("X-Internal-Token", "wrong-token")
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void mismatchedTenantHeaderAndParamShouldReturn403() throws Exception {
        mockMvc.perform(get("/api/internal/flight/airports/PVG")
                        .header("X-Internal-Token", INTERNAL_TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void internalEndpointsShouldReturnStandardRAndDecimalStrings() throws Exception {
        when(payloadService.resolvePayload(10L)).thenReturn(new FlightDtos.PayloadResolveVO(
                10L, "102000.000", "612.000", 0, "0.000", "0.000", "PAYLOAD_INFO"));
        when(airportService.batchGetByCodes(any())).thenReturn(Map.of(
                "PVG", new FlightDtos.AirportVO(1L, "PVG", "上海浦东", "SHA", "CN", "D", "CM", 120, 168, 336, "NORMAL")));
        when(rfsRouteService.matchRfsRoute("PVG", "HGH", LocalDate.of(2026, 6, 1)))
                .thenReturn(new FlightDtos.RfsRouteVO(1L, "PVG", "HGH", 3, LocalDate.of(2026, 1, 1), null, 1, "NORMAL"));
        when(transitRuleService.validateTransitConnections(any()))
                .thenReturn(new FlightDtos.TransitValidateResult(true, null, null, null, "中转衔接时间校验通过"));
        when(dynamicService.listByDateRange(any(), any(), any(), any(), any(Boolean.class)))
                .thenReturn(List.of(new FlightDtos.DynamicLegVO(
                        10L, "CK", "221", LocalDate.of(2026, 6, 1), "PVG", "LAX", 1, "B77F", "B-2076",
                        "C", "NORMAL", "I",
                        LocalDateTime.of(2026, 6, 1, 1, 30), LocalDateTime.of(2026, 6, 1, 14, 30),
                        null, null, null, null, 0, null, 0)));

        mockMvc.perform(get("/api/internal/flight/payloads/resolve")
                        .header("X-Internal-Token", INTERNAL_TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1")
                        .param("dynamicLegId", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.maxWeight").value("102000.000"))
                .andExpect(jsonPath("$.data.maxVolume").value("612.000"));

        mockMvc.perform(post("/api/internal/flight/airports/batch")
                        .header("X-Internal-Token", INTERNAL_TOKEN)
                        .header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"airportCodes\":[\"PVG\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.PVG.airportCode").value("PVG"));

        mockMvc.perform(get("/api/internal/flight/rfs-routes/match")
                        .header("X-Internal-Token", INTERNAL_TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1")
                        .param("depAirportCode", "PVG")
                        .param("arrAirportCode", "HGH")
                        .param("flightDate", "2026-06-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.transHours").value(3));

        mockMvc.perform(post("/api/internal/flight/transit/validate")
                        .header("X-Internal-Token", INTERNAL_TOKEN)
                        .header("X-Tenant-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":1,\"legs\":[{\"depAirportCode\":\"PVG\",\"arrAirportCode\":\"LAX\",\"di\":\"I\",\"planDepTimeLc\":\"2026-06-01 01:30:00\",\"planArrTimeLc\":\"2026-06-01 14:30:00\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true));

        mockMvc.perform(get("/api/internal/flight/dynamics/date-range")
                        .header("X-Internal-Token", INTERNAL_TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1")
                        .param("startDate", "2026-06-01")
                        .param("endDate", "2026-06-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].carrierCode").value("CK"))
                .andExpect(jsonPath("$.data[0].flightNo").value("221"));
    }
}
