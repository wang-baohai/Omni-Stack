package com.omni.flight.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.GatewayPreAuthenticationFilter;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServicePathPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 运力服务公共 Starter 安全预认证回归测试。
 *
 * @author Omni-Stack Team
 */
class FlightStarterSecurityTest {

    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void should_reject_without_gateway_header_and_bind_with_valid_header() throws Exception {
        ServiceIdentityProperties props = new ServiceIdentityProperties();
        props.setName("omni-flight");
        props.setDisplayName("Flight");
        GatewayPreAuthenticationFilter filter = new GatewayPreAuthenticationFilter(
                props, new ServicePathPolicy(props), new ObjectMapper());

        MockHttpServletRequest unauth = new MockHttpServletRequest("GET", "/api/flight/dynamics/list");
        MockHttpServletResponse unauthRes = new MockHttpServletResponse();
        filter.doFilter(unauth, unauthRes, (req, res) -> {});
        assertThat(unauthRes.getStatus()).isEqualTo(403);

        MockHttpServletRequest ok = new MockHttpServletRequest("GET", "/api/flight/dynamics/list");
        ok.addHeader("X-Gateway-Forwarded", "true");
        ok.addHeader("X-User-Id", "1");
        ok.addHeader("X-Tenant-Id", "1");
        ok.addHeader("X-User-Name", "admin");
        ok.addHeader("X-User-Scopes", "flight:schedule:list");
        MockHttpServletResponse okRes = new MockHttpServletResponse();
        filter.doFilter(ok, okRes, (req, res) ->
                assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                        .extracting("authority").contains("flight:schedule:list"));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
