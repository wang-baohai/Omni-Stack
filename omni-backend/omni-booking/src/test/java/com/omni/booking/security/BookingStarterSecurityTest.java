package com.omni.booking.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.GatewayPreAuthenticationFilter;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceIdentityFilter;
import com.omni.common.service.identity.ServicePathPolicy;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 订舱微服务公共 Starter 预认证与身份失败关闭集成回归测试。
 *
 * @author Omni-Stack Team
 */
class BookingStarterSecurityTest {

    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void should_reject_direct_request_without_gateway_forwarded_header() throws Exception {
        GatewayPreAuthenticationFilter filter = gatewayFilter();
        MockHttpServletRequest request = businessRequest();
        request.removeHeader("X-Gateway-Forwarded");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> invoked.set(true));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(invoked).isFalse();
    }

    @Test
    void should_bind_authorities_and_clear_security_context() throws Exception {
        GatewayPreAuthenticationFilter filter = gatewayFilter();
        MockHttpServletRequest request = businessRequest();
        request.addHeader("X-User-Roles", "CARGO_CONTROLLER");
        request.addHeader("X-User-Scopes", "booking:reservation:create booking:approve:confirm");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("controller1");
            assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                    .extracting("authority")
                    .containsExactlyInAnyOrder(
                            "ROLE_CARGO_CONTROLLER", "booking:reservation:create", "booking:approve:confirm");
        });

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void should_fail_closed_without_tenant_identity_and_clear_after_valid_request() throws Exception {
        ServiceIdentityFilter filter = identityFilter();
        MockHttpServletRequest badReq = businessRequest();
        badReq.removeHeader("X-Tenant-Id");
        MockHttpServletResponse badRes = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean();

        filter.doFilter(badReq, badRes, (req, res) -> invoked.set(true));
        assertThat(badRes.getStatus()).isEqualTo(401);
        assertThat(invoked).isFalse();

        MockHttpServletRequest okReq = businessRequest();
        MockHttpServletResponse okRes = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            assertThat(ServiceIdentityContext.require().userId()).isEqualTo(21L);
            assertThat(ServiceIdentityContext.require().tenantId()).isEqualTo(1L);
            assertThat(ServiceIdentityContext.require().username()).isEqualTo("controller1");
        };
        filter.doFilter(okReq, okRes, chain);
        assertThatThrownBy(ServiceIdentityContext::require).isInstanceOf(BusinessException.class);
    }

    private GatewayPreAuthenticationFilter gatewayFilter() {
        ServiceIdentityProperties properties = properties();
        return new GatewayPreAuthenticationFilter(
                properties, new ServicePathPolicy(properties), new ObjectMapper());
    }

    private ServiceIdentityFilter identityFilter() {
        ServiceIdentityProperties properties = properties();
        return new ServiceIdentityFilter(new ServicePathPolicy(properties), new ObjectMapper());
    }

    private ServiceIdentityProperties properties() {
        ServiceIdentityProperties properties = new ServiceIdentityProperties();
        properties.setName("omni-booking");
        properties.setDisplayName("Booking");
        return properties;
    }

    private MockHttpServletRequest businessRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/booking/reservations/list");
        request.addHeader("X-Gateway-Forwarded", "true");
        request.addHeader("X-User-Id", "21");
        request.addHeader("X-Tenant-Id", "1");
        request.addHeader("X-User-Name", "controller1");
        return request;
    }
}
