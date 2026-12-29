package com.omni.booking.service.impl;

import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgFlightQuota;
import com.omni.booking.entity.BkgFlightSpSale;
import com.omni.booking.mapper.BkgFlightQuotaMapper;
import com.omni.booking.mapper.BkgFlightSpSaleMapper;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 多航段可售销售政策交集与外部运价交集开关单元测试。
 */
@ExtendWith(MockitoExtension.class)
class RouteAvailabilityServiceImplTest {

    @Mock
    private BkgFlightQuotaMapper quotaMapper;
    @Mock
    private BkgFlightSpSaleMapper spSaleMapper;
    @Mock
    private BookingConfigFlagService configFlagService;
    @Mock
    private PricingInternalClient pricingInternalClient;

    @InjectMocks
    private RouteAvailabilityServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void selectSalesPolicyCodesShouldRespectExternalValidationFlag() {
        BkgFlightQuota q1 = new BkgFlightQuota();
        q1.setId(1L);
        q1.setActype("A333");
        BkgFlightQuota q2 = new BkgFlightQuota();
        q2.setId(2L);
        q2.setActype("B77F");
        when(quotaMapper.selectById(1L)).thenReturn(q1);
        when(quotaMapper.selectById(2L)).thenReturn(q2);

        when(spSaleMapper.selectList(any())).thenReturn(
                List.of(sp("STD_112"), sp("CONTRACT"), sp("PM")),
                List.of(sp("STD_112"), sp("CONTRACT")));

        BookingSpaceDtos.RouteSalesPolicyQuery query = new BookingSpaceDtos.RouteSalesPolicyQuery();
        query.setFlightQuotaIds(List.of(1L, 2L));
        query.setOrigin("PEK");
        query.setDest("LAX");
        query.setDi("I");

        // 开关关闭（默认）：本地交集 {STD_112, CONTRACT} ∩ 外部 {CONTRACT, PM} = {CONTRACT}
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_SALES_POLICY_EXTERNAL)).thenReturn(false);
        when(pricingInternalClient.matchSalesPolicies(eq(1L), any())).thenReturn(R.ok(List.of("CONTRACT", "PM")));
        assertThat(service.selectSalesPolicyCodes(query)).containsExactly("CONTRACT");

        // 开关开启：跳过外部校验，仅返回本地交集 {CONTRACT, STD_112}
        when(spSaleMapper.selectList(any())).thenReturn(
                List.of(sp("STD_112"), sp("CONTRACT"), sp("PM")),
                List.of(sp("STD_112"), sp("CONTRACT")));
        when(configFlagService.isEnabled(BookingSpaceDtos.FLAG_SALES_POLICY_EXTERNAL)).thenReturn(true);
        assertThat(service.selectSalesPolicyCodes(query)).containsExactly("CONTRACT", "STD_112");
        verify(pricingInternalClient, never()).listBasePolicies(any(), any());
    }

    private BkgFlightSpSale sp(String code) {
        BkgFlightSpSale s = new BkgFlightSpSale();
        s.setSalesPolicyCode(code);
        s.setStatus("OPEN");
        return s;
    }
}
