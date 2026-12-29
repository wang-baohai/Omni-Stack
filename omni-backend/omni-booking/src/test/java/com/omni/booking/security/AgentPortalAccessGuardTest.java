package com.omni.booking.security;

import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgAgentPortalUser;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.mapper.BkgAgentPortalUserMapper;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.booking.mapper.BkgPortalNotificationMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.service.BookingAllocateService;
import com.omni.booking.service.BookingChangeService;
import com.omni.booking.service.BookingService;
import com.omni.booking.service.impl.BookingPortalServiceImpl;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-08 Step 8.3 代理人门户访问守卫与权威身份覆写单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AgentPortalAccessGuardTest {

    @Mock private BkgAgentPortalUserMapper portalUserMapper;
    @Mock private BkgReservationMapper reservationMapper;
    @Mock private BkgChangeRequestMapper changeRequestMapper;
    @Mock private BkgPortalNotificationMapper notificationMapper;
    @Mock private BookingService bookingService;
    @Mock private BookingAllocateService allocateService;
    @Mock private BookingChangeService changeService;
    @Mock private PricingInternalClient pricingInternalClient;

    private AgentPortalAccessGuard guard;
    private BookingPortalServiceImpl portalService;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(301L, 1L, "agent01"));
        guard = new AgentPortalAccessGuard(portalUserMapper);
        portalService = new BookingPortalServiceImpl(
                guard, reservationMapper, changeRequestMapper, notificationMapper,
                bookingService, allocateService, changeService, pricingInternalClient);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void missingCargoAgentRoleShouldThrow403() {
        setAuth("ROLE_USER");
        assertThatThrownBy(() -> guard.requireActiveAgent())
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(403);
    }

    @Test
    void inactivePortalBindingShouldThrow403() {
        setAuth("ROLE_CARGO_AGENT");
        BkgAgentPortalUser disabled = new BkgAgentPortalUser();
        disabled.setUserId(301L);
        disabled.setStatus("DISABLED");
        when(portalUserMapper.selectOne(any())).thenReturn(disabled);

        assertThatThrownBy(() -> guard.requireActiveAgent())
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(403);
    }

    @Test
    void vipAccountAccessingOtherVipReservationShouldThrow403() {
        BookingDownstreamDtos.AgentPortalProfileVO profile = new BookingDownstreamDtos.AgentPortalProfileVO(
                301L, 1L, 50L, "AGT001", "SH0001", "VIP_A", "ACTIVE");
        BkgReservation otherVip = new BkgReservation();
        otherVip.setOwnParticipantCode("AGT001");
        otherVip.setVipParticipantCode("VIP_B");

        assertThatThrownBy(() -> guard.assertOwnsReservation(profile, otherVip))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getCode())
                .isEqualTo(403);
    }

    @Test
    void forgedOwnParticipantCodeShouldBeForceOverriddenByPortalService() {
        setAuth("ROLE_CARGO_AGENT");
        BkgAgentPortalUser active = new BkgAgentPortalUser();
        active.setUserId(301L);
        active.setAgentPartnerId(50L);
        active.setAgentCode("AGT_REAL");
        active.setAccAgentCode("SH9999");
        active.setVipCode("VIP_REAL");
        active.setStatus("ACTIVE");
        when(portalUserMapper.selectOne(any())).thenReturn(active);

        BookingCoreDtos.BookingSaveRequest forgedReq = new BookingCoreDtos.BookingSaveRequest();
        forgedReq.setOwnParticipantCode("AGT_FAKE");
        forgedReq.setAccAgentCode("FAKE00");
        forgedReq.setVipParticipantCode("VIP_FAKE");
        forgedReq.setBookedFrom("WEB");

        portalService.createMyReservation(forgedReq);

        ArgumentCaptor<BookingCoreDtos.BookingSaveRequest> captor =
                ArgumentCaptor.forClass(BookingCoreDtos.BookingSaveRequest.class);
        verify(bookingService).create(captor.capture(), eq(true));
        assertThat(captor.getValue().getOwnParticipantCode()).isEqualTo("AGT_REAL");
        assertThat(captor.getValue().getAccAgentCode()).isEqualTo("SH9999");
        assertThat(captor.getValue().getVipParticipantCode()).isEqualTo("VIP_REAL");
        assertThat(captor.getValue().getBookedFrom()).isEqualTo("PORTAL");
    }

    private void setAuth(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("agent01", "N/A", List.of(new SimpleGrantedAuthority(role))));
    }
}
