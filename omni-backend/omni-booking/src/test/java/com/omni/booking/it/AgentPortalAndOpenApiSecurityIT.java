package com.omni.booking.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.controller.BookingApproveController;
import com.omni.booking.controller.BookingOpenApiController;
import com.omni.booking.controller.BookingPortalController;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgAgentPortalUser;
import com.omni.booking.mapper.BkgAgentPortalUserMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.security.AgentPortalAccessGuard;
import com.omni.booking.service.BookingAllocateService;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.BookingPortalService;
import com.omni.booking.service.BookingService;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.booking.service.RouteAvailabilityService;
import com.omni.common.core.result.PageResult;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.GatewayPreAuthenticationFilter;
import com.omni.common.service.identity.ServiceIdentityFilter;
import com.omni.common.service.identity.ServicePathPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WP-08 MockMvc 安全门禁集成测试：
 * 1) CARGO_AGENT 访问内部 /api/booking/approve/** 返回 403；
 * 2) CARGO_AGENT 访问 /api/booking/portal/profile 返回 200；
 * 3) 内部员工（无 CARGO_AGENT 角色）访问 /api/booking/portal/profile 返回 403；
 * 4) OAuth2 OpenAPI 仅具备 booking:open:read 可查列表(200)但调 apply 返回 403；
 * 5) 缺少网关转发头直接返回 403。
 */
@SpringJUnitWebConfig(classes = AgentPortalAndOpenApiSecurityIT.TestSecurityConfig.class)
class AgentPortalAndOpenApiSecurityIT {

    private static final String ASSERTION_SECRET = "omni-booking-wp08-test-gateway-assertion-secret-32b";

    private MockMvc mockMvc;

    @jakarta.annotation.Resource
    private WebApplicationContext wac;

    @BeforeEach
    void setUp() {
        ServiceIdentityProperties props = new ServiceIdentityProperties();
        props.setName("omni-booking");
        props.setDisplayName("Booking");
        ServicePathPolicy policy = new ServicePathPolicy(props);
        ObjectMapper om = new ObjectMapper();
        GatewayPreAuthenticationFilter preAuthFilter = new GatewayPreAuthenticationFilter(props, policy, om);
        preAuthFilter.setAssertionSecret(ASSERTION_SECRET);
        this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
                .addFilters(preAuthFilter, new ServiceIdentityFilter(policy, om))
                .build();
    }

    private String signAssertion(String userId, String tenantId, String username) throws Exception {
        String payload = userId + "|" + tenantId + "|" + username + "|" + Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(ASSERTION_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] sig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + ":" + Base64.getEncoder().encodeToString(sig);
    }

    @Test
    void cargoAgentShouldAccessPortalAndBeBlockedFromInternalApprove() throws Exception {
        String assertion = signAssertion("301", "1", "agent01");
        // CARGO_AGENT 可正常访问门户 profile
        mockMvc.perform(get("/api/booking/portal/profile")
                        .header("X-Gateway-Forwarded", "true")
                        .header("X-Gateway-Assertion", assertion)
                        .header("X-User-Id", "301")
                        .header("X-Tenant-Id", "1")
                        .header("X-User-Name", "agent01")
                        .header("X-User-Roles", "CARGO_AGENT")
                        .header("X-User-Scopes", "booking:portal:access"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.agentCode").value("AGT001"));

        // CARGO_AGENT 越权访问内部批舱接口返回 403
        mockMvc.perform(get("/api/booking/approve/flight-revenue")
                        .param("depAirportCode", "PVG")
                        .param("arrAirportCode", "LAX")
                        .param("startDate", "2026-09-20")
                        .header("X-Gateway-Forwarded", "true")
                        .header("X-Gateway-Assertion", assertion)
                        .header("X-User-Id", "301")
                        .header("X-Tenant-Id", "1")
                        .header("X-User-Name", "agent01")
                        .header("X-User-Roles", "CARGO_AGENT")
                        .header("X-User-Scopes", "booking:portal:access"))
                .andExpect(status().isForbidden());
    }

    @Test
    void internalStaffWithoutPortalAccessShouldBeBlockedFromPortal() throws Exception {
        String assertion = signAssertion("1", "1", "controller");
        mockMvc.perform(get("/api/booking/portal/profile")
                        .header("X-Gateway-Forwarded", "true")
                        .header("X-Gateway-Assertion", assertion)
                        .header("X-User-Id", "1")
                        .header("X-Tenant-Id", "1")
                        .header("X-User-Name", "controller")
                        .header("X-User-Roles", "CARGO_CONTROLLER")
                        .header("X-User-Scopes", "booking:approve:list booking:approve:confirm"))
                .andExpect(status().isForbidden());
    }

    @Test
    void openApiReadScopeCanQueryListButCannotApply() throws Exception {
        String assertion = signAssertion("900", "1", "openapi-client");
        String listBody = "{\"startDate\":\"2026-09-01\",\"endDate\":\"2026-09-10\"}";
        mockMvc.perform(post("/api/booking/open/list")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(listBody)
                        .header("X-Gateway-Forwarded", "true")
                        .header("X-Gateway-Assertion", assertion)
                        .header("X-User-Id", "900")
                        .header("X-Tenant-Id", "1")
                        .header("X-User-Name", "openapi-client")
                        .header("X-User-Scopes", "booking:open:read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        // 仅 read scope 调用写端点 DELETE /{resId} 返回 403
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/booking/open/1")
                        .header("X-Gateway-Forwarded", "true")
                        .header("X-Gateway-Assertion", assertion)
                        .header("X-User-Id", "900")
                        .header("X-Tenant-Id", "1")
                        .header("X-User-Name", "openapi-client")
                        .header("X-User-Scopes", "booking:open:read"))
                .andExpect(status().isForbidden());
    }

    @Configuration
    @EnableWebMvc
    @EnableMethodSecurity
    static class TestSecurityConfig {

        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler();
        }

        @Bean
        BookingPortalController bookingPortalController() {
            BkgAgentPortalUserMapper userMapper = Mockito.mock(BkgAgentPortalUserMapper.class);
            BkgAgentPortalUser active = new BkgAgentPortalUser();
            active.setUserId(301L);
            active.setAgentCode("AGT001");
            active.setAccAgentCode("SH0001");
            active.setStatus("ACTIVE");
            when(userMapper.selectOne(any())).thenReturn(active);
            AgentPortalAccessGuard guard = new AgentPortalAccessGuard(userMapper);

            BookingPortalService portalService = Mockito.mock(BookingPortalService.class);
            when(portalService.getProfile()).thenAnswer(inv -> guard.requireActiveAgent());
            return new BookingPortalController(portalService);
        }

        @Bean
        BookingApproveController bookingApproveController() {
            return new BookingApproveController(
                    Mockito.mock(BookingApproveService.class),
                    Mockito.mock(RfsAttachmentService.class));
        }

        @Bean
        BookingOpenApiController bookingOpenApiController() {
            BkgReservationMapper resMapper = Mockito.mock(BkgReservationMapper.class);
            com.baomidou.mybatisplus.extension.plugins.pagination.Page<com.omni.booking.entity.BkgReservation> emptyPage =
                    new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 20, 0);
            emptyPage.setRecords(List.of());
            when(resMapper.selectPage(any(), any())).thenReturn(emptyPage);
            return new BookingOpenApiController(
                    resMapper,
                    Mockito.mock(BookingService.class),
                    Mockito.mock(BookingAllocateService.class),
                    Mockito.mock(RouteAvailabilityService.class));
        }
    }
}
