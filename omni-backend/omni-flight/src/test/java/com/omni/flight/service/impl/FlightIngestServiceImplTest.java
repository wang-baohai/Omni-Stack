package com.omni.flight.service.impl;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltDynamicFlight;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.mapper.FltDynamicChangeLogMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltIngestLogMapper;
import com.omni.flight.service.FlightTimeZoneService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 多源航班接入清洗单元测试：幂等去重、人工锁跳过、DI 归一与机型变更检测。
 */
@ExtendWith(MockitoExtension.class)
class FlightIngestServiceImplTest {

    @Mock private FltDynamicFlightMapper dynamicFlightMapper;
    @Mock private FltDynamicLegMapper dynamicLegMapper;
    @Mock private FltDynamicChangeLogMapper changeLogMapper;
    @Mock private FltIngestLogMapper ingestLogMapper;
    @Mock private FlightTimeZoneService timeZoneService;
    @Mock private ReliableMessageRelay reliableMessageRelay;

    @InjectMocks
    private FlightIngestServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void shouldNormalizeDiAndSkipLockedFlightAndEmitActypeChangeOnUpdate() {
        assertThat(FlightIngestServiceImpl.normalizeRawDi("SR")).isEqualTo("I");
        assertThat(FlightIngestServiceImpl.normalizeRawDi("R")).isEqualTo("I");
        assertThat(FlightIngestServiceImpl.normalizeRawDi("D")).isEqualTo("D");

        // 1. 人工锁定的航段必须被跳过
        FltDynamicLeg locked = new FltDynamicLeg();
        locked.setId(50L);
        locked.setIsManualLock(1);
        when(ingestLogMapper.selectCount(any())).thenReturn(0L);
        when(dynamicLegMapper.selectOne(any())).thenReturn(locked);

        FlightSsotDtos.StandardFlightSegmentDTO seg = sampleSegment("FOC-001", "B74F");
        FlightSsotDtos.IngestResultVO skipped = service.ingestSegment(seg);
        assertThat(skipped.processStatus()).isEqualTo("SKIPPED_LOCK");

        // 2. 未锁定的航段机型发生变更 -> hasActypeChange=1 且 Outbox 携带 ACTYPE_CHANGE
        FltDynamicLeg existing = new FltDynamicLeg();
        existing.setId(51L);
        existing.setTenantId(1L);
        existing.setFlightId(10L);
        existing.setCarrierCode("CK");
        existing.setFlightNo("221");
        existing.setFlightDate(LocalDate.of(2026, 6, 1));
        existing.setDepAirportCode("PVG");
        existing.setArrAirportCode("LAX");
        existing.setActype("B77F");
        existing.setFlightStatus("NORMAL");
        existing.setPlanDepTimeLc(LocalDateTime.of(2026, 6, 1, 13, 0));
        existing.setPlanArrTimeLc(LocalDateTime.of(2026, 6, 1, 8, 30));
        existing.setIsManualLock(0);
        existing.setRecCount(1);

        when(dynamicLegMapper.selectOne(any())).thenReturn(existing);
        FlightSsotDtos.IngestResultVO updated = service.ingestSegment(sampleSegment("FOC-002", "B74F"));
        assertThat(updated.processStatus()).isEqualTo("UPDATED");
        assertThat(existing.getHasActypeChange()).isEqualTo(1);
        assertThat(existing.getRecCount()).isEqualTo(2);

        ArgumentCaptor<Object> cap = ArgumentCaptor.forClass(Object.class);
        verify(reliableMessageRelay).send(eq(FlightDynamicServiceImpl.FLIGHT_DOMAIN_BINDING), cap.capture(), eq(1L), any());
        FlightDtos.FlightDynamicChangedEvent evt = (FlightDtos.FlightDynamicChangedEvent) cap.getValue();
        assertThat(evt.changeCodes()).contains("ACTYPE_CHANGE");
        assertThat(evt.oldActype()).isEqualTo("B77F");
        assertThat(evt.actype()).isEqualTo("B74F");
    }

    private FlightSsotDtos.StandardFlightSegmentDTO sampleSegment(String segId, String actype) {
        FlightSsotDtos.StandardFlightSegmentDTO seg = new FlightSsotDtos.StandardFlightSegmentDTO();
        seg.setSourceSystem("FOC");
        seg.setSourceSegmentId(segId);
        seg.setCarrierCode("CK");
        seg.setFlightNo("221");
        seg.setFlightDate(LocalDate.of(2026, 6, 1));
        seg.setDepAirportCode("PVG");
        seg.setArrAirportCode("LAX");
        seg.setActype(actype);
        seg.setRawDi("SI");
        seg.setFlightStatus("NORMAL");
        seg.setPlanDepTimeLc(LocalDateTime.of(2026, 6, 1, 13, 0));
        seg.setPlanArrTimeLc(LocalDateTime.of(2026, 6, 1, 8, 30));
        return seg;
    }
}
