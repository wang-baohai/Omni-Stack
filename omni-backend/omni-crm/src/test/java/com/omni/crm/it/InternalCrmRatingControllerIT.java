package com.omni.crm.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.result.GlobalExceptionHandler;
import com.omni.common.service.config.ServiceIdentityProperties;
import com.omni.common.service.identity.ServicePathPolicy;
import com.omni.common.service.internal.InternalApiAuthenticationFilter;
import com.omni.crm.controller.InternalCrmRatingController;
import com.omni.crm.service.CrmCustomerRatingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WP-03 CRM 客户评级内部接口 MockMvc 安全与契约测试。
 */
@ExtendWith(MockitoExtension.class)
class InternalCrmRatingControllerIT {

    private static final String TOKEN = "crm-internal-secret";

    @Mock
    private CrmCustomerRatingService ratingService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ServiceIdentityProperties props = new ServiceIdentityProperties();
        props.setName("omni-crm");
        props.getInternalApi().setToken(TOKEN);
        InternalApiAuthenticationFilter filter = new InternalApiAuthenticationFilter(
                props, new ServicePathPolicy(props), new ObjectMapper());
        mockMvc = MockMvcBuilders.standaloneSetup(new InternalCrmRatingController(ratingService))
                .addFilters(filter)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void shouldEnforceTokenAndTenantAndReturnRating() throws Exception {
        mockMvc.perform(get("/api/internal/crm/customer-rating/query")
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1")
                        .param("agentSixCode", "AGT001")
                        .param("stationCode", "PVG")
                        .param("di", "I"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/internal/crm/customer-rating/query")
                        .header("X-Internal-Token", TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "2")
                        .param("agentSixCode", "AGT001")
                        .param("stationCode", "PVG")
                        .param("di", "I"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403));

        when(ratingService.queryRating("AGT001", "PVG", "I"))
                .thenReturn(new CrmCustomerRatingService.RatingResult("AGT001", "PVG", "I", "S", "96.5", true));

        mockMvc.perform(get("/api/internal/crm/customer-rating/query")
                        .header("X-Internal-Token", TOKEN)
                        .header("X-Tenant-Id", "1")
                        .param("tenantId", "1")
                        .param("agentSixCode", "AGT001")
                        .param("stationCode", "PVG")
                        .param("di", "I"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.ratingResult").value("S"))
                .andExpect(jsonPath("$.data.ratingScore").value("96.5"));
    }
}
