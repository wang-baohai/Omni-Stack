package com.omni.flight.service.impl;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltDynamicFlight;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltDynamicChangeLogMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltRfsRouteMapper;
import com.omni.flight.mapper.FltTransitConnectRuleMapper;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightTimeZoneService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 航班动态服务单元测试（防重、跨国际日期变更线 UTC 校验、C(n,2) 逻辑航段展开、8 态流转、乐观锁与显式租户 Outbox）。
 */
@ExtendWith(MockitoExtension.class)
class FlightDynamicServiceImplTest {

    @Mock private FltDynamicLegMapper dynamicLegMapper;
    @Mock private FltDynamicFlightMapper dynamicFlightMapper;
    @Mock private FltDynamicChangeLogMapper changeLogMapper;
    @Mock private FltAirportMapper airportMapper;
    @Mock private FltRfsRouteMapper rfsRouteMapper;
    @Mock private FltTransitConnectRuleMapper transitRuleMapper;
    @Mock private FltAircraftPayloadTemplateMapper payloadTemplateMapper;
    @Mock private FlightAirportService airportService;
    @Mock private FlightTimeZoneService timeZoneService;
    @Mock private ReliableMessageRelay reliableMessageRelay;

    @InjectMocks
    private FlightDynamicServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        lenient().when(timeZoneService.lcToInstant(any(), any())).thenAnswer(inv -> {
            String ap = inv.getArgument(0);
            LocalDateTime lc = inv.getArgument(1);
            if (lc == null) {
                return null;
            }
            ZoneId zone = "LAX".equals(ap) ? ZoneId.of("America/Los_Angeles") : ZoneId.of("Asia/Shanghai");
            return ZonedDateTime.of(lc, zone).toInstant();
        });
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void createShouldRejectDuplicateNaturalKey() {
        when(dynamicLegMapper.selectCount(any())).thenReturn(1L);
        FlightDtos.DynamicLegSaveRequest req = new FlightDtos.DynamicLegSaveRequest();
        req.setCarrierCode("CK");
        req.setFlightNo("221");
        req.setFlightDate(LocalDate.of(2026, 5, 1));
        req.setDepAirportCode("PVG");
        req.setArrAirportCode("LAX");
        req.setActype("B77F");
        req.setPlanDepTimeLc(LocalDateTime.of(2026, 5, 1, 13, 0));
        req.setPlanArrTimeLc(LocalDateTime.of(2026, 5, 1, 9, 30)); // 跨国际日期变更线，UTC 仍晚于起飞

        assertThatThrownBy(() -> service.createDynamicLeg(req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已存在");
    }

    @Test
    void upsertFlightWithThreeStopsShouldExpandPhysicalAndLogicalLegsWithoutPollution() {
        when(dynamicFlightMapper.selectOne(any())).thenReturn(null);
        when(dynamicLegMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> {
            FltDynamicFlight f = inv.getArgument(0);
            f.setId(99L);
            return 1;
        }).when(dynamicFlightMapper).insert(any(FltDynamicFlight.class));
        long[] legSeq = {1L};
        doAnswer(inv -> {
            FltDynamicLeg l = inv.getArgument(0);
            l.setId(legSeq[0]++);
            return 1;
        }).when(dynamicLegMapper).insert(any(FltDynamicLeg.class));

        FlightSsotDtos.DynamicFlightUpsertRequest req = new FlightSsotDtos.DynamicFlightUpsertRequest();
        req.setCarrierCode("MU");
        req.setFlightNo("583");
        req.setFlightDate(LocalDate.of(2026, 1, 15));
        req.setLoadType("P");

        FlightSsotDtos.DynamicFlightLegInput leg1 = new FlightSsotDtos.DynamicFlightLegInput();
        leg1.setDepAirportCode("PEK");
        leg1.setArrAirportCode("PVG");
        leg1.setActype("A359");
        leg1.setPlanDepTimeLc(LocalDateTime.of(2026, 1, 15, 7, 30));
        leg1.setPlanArrTimeLc(LocalDateTime.of(2026, 1, 15, 9, 50));

        FlightSsotDtos.DynamicFlightLegInput leg2 = new FlightSsotDtos.DynamicFlightLegInput();
        leg2.setDepAirportCode("PVG");
        leg2.setArrAirportCode("LAX");
        leg2.setActype("A359");
        // PVG 13:00 (UTC 05:00) -> LAX 08:30 (UTC 16:30) 跨国际日期变更线合法！
        leg2.setPlanDepTimeLc(LocalDateTime.of(2026, 1, 15, 13, 0));
        leg2.setPlanArrTimeLc(LocalDateTime.of(2026, 1, 15, 8, 30));

        req.setPhysicalLegs(List.of(leg1, leg2));

        FlightSsotDtos.DynamicFlightDetailVO detail = service.upsertFlightWithLegs(req);
        assertThat(detail.voyage()).isEqualTo("PEK-PVG-LAX");
        assertThat(detail.legs()).hasSize(3); // PEK-PVG(PHYSICAL), PEK-LAX(LOGICAL), PVG-LAX(PHYSICAL)
        assertThat(detail.legs()).anyMatch(l -> "PEK".equals(l.depAirportCode()) && "LAX".equals(l.arrAirportCode())
                && "LOGICAL".equals(l.legType()) && "13".equals(l.seqNo()));
        assertThat(detail.legs()).filteredOn(l -> "PHYSICAL".equals(l.legType())).hasSize(2);
    }

    @Test
    void transitionStatusShouldForbidIllegalRollbackAllowCancelRecoverAndSendOutbox() {
        FltDynamicLeg departed = new FltDynamicLeg();
        departed.setId(10L);
        departed.setTenantId(1L);
        departed.setFlightStatus("DEPARTED");
        when(dynamicLegMapper.selectById(10L)).thenReturn(departed);

        FlightDtos.DynamicLegStatusRequest rollback = new FlightDtos.DynamicLegStatusRequest();
        rollback.setFlightStatus("NORMAL");
        assertThatThrownBy(() -> service.transitionStatus(10L, rollback))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已起飞");

        FltDynamicLeg normal = new FltDynamicLeg();
        normal.setId(11L);
        normal.setTenantId(7L);
        normal.setCarrierCode("CK");
        normal.setFlightNo("221");
        normal.setFlightDate(LocalDate.of(2026, 5, 1));
        normal.setDepAirportCode("PVG");
        normal.setArrAirportCode("LAX");
        normal.setActype("B77F");
        normal.setFlightStatus("NORMAL");
        normal.setPlanDepTimeLc(LocalDateTime.of(2026, 5, 1, 1, 30));
        normal.setPlanArrTimeLc(LocalDateTime.of(2026, 5, 1, 14, 30));
        when(dynamicLegMapper.selectById(11L)).thenReturn(normal);
        when(dynamicLegMapper.updateById(any(FltDynamicLeg.class))).thenReturn(1);

        FlightDtos.DynamicLegStatusRequest cancel = new FlightDtos.DynamicLegStatusRequest();
        cancel.setFlightStatus("CANCEL");
        service.transitionStatus(11L, cancel);

        ArgumentCaptor<Object> payloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(reliableMessageRelay).send(
                eq(FlightDynamicServiceImpl.FLIGHT_DOMAIN_BINDING),
                payloadCaptor.capture(),
                eq(7L),
                any());
        FlightDtos.FlightDynamicChangedEvent evt = (FlightDtos.FlightDynamicChangedEvent) payloadCaptor.getValue();
        assertThat(evt.changeCodes()).contains("CANCEL");
    }

    @Test
    void transitionStatusShouldThrow409OnOptimisticLockConflict() {
        FltDynamicLeg normal = new FltDynamicLeg();
        normal.setId(12L);
        normal.setTenantId(1L);
        normal.setFlightStatus("NORMAL");
        when(dynamicLegMapper.selectById(12L)).thenReturn(normal);
        when(dynamicLegMapper.updateById(any(FltDynamicLeg.class))).thenReturn(0);

        FlightDtos.DynamicLegStatusRequest delay = new FlightDtos.DynamicLegStatusRequest();
        delay.setFlightStatus("DELAYED");
        delay.setVersion(0);
        assertThatThrownBy(() -> service.transitionStatus(12L, delay))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("并发冲突");
    }
}
