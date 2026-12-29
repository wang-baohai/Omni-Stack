package com.omni.flight.service.impl;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltDynamicFlight;
import com.omni.flight.entity.FltSchedule;
import com.omni.flight.entity.FltScheduleLeg;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltPayloadMapper;
import com.omni.flight.mapper.FltScheduleLegMapper;
import com.omni.flight.mapper.FltScheduleLogMapper;
import com.omni.flight.mapper.FltScheduleMapper;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightTimeZoneService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 班期计划引擎单元测试：冲突检测（日期区间×周班期）与人工锁保护跳过重建。
 */
@ExtendWith(MockitoExtension.class)
class FlightScheduleServiceImplTest {

    @Mock private FltScheduleMapper scheduleMapper;
    @Mock private FltScheduleLegMapper scheduleLegMapper;
    @Mock private FltScheduleLogMapper scheduleLogMapper;
    @Mock private FltDynamicFlightMapper dynamicFlightMapper;
    @Mock private FltDynamicLegMapper dynamicLegMapper;
    @Mock private FltPayloadMapper payloadMapper;
    @Mock private FltAircraftPayloadTemplateMapper templateMapper;
    @Mock private FlightAirportService airportService;
    @Mock private FlightTimeZoneService timeZoneService;
    @Mock private ReliableMessageRelay reliableMessageRelay;

    @InjectMocks
    private FlightScheduleServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void saveScheduleShouldRejectOverlappingDateAndWeekday() {
        FltSchedule existing = new FltSchedule();
        existing.setId(9L);
        existing.setCarrierCode("CK");
        existing.setFlightNo("221");
        existing.setPlanStartDate(LocalDate.of(2026, 1, 1));
        existing.setPlanEndDate(null); // 长期有效
        existing.setWeekDays("135");
        when(scheduleMapper.selectList(any())).thenReturn(List.of(existing));

        FlightSsotDtos.ScheduleSaveRequest req = new FlightSsotDtos.ScheduleSaveRequest();
        req.setSchType("OWN");
        req.setCarrierCode("CK");
        req.setFlightNo("221");
        req.setFlightCategory("C");
        req.setPlanStartDate(LocalDate.of(2026, 6, 1));
        req.setPlanEndDate(LocalDate.of(2026, 12, 31));
        req.setWeekDays("236"); // 周3重叠
        FlightSsotDtos.ScheduleLegInput leg = new FlightSsotDtos.ScheduleLegInput();
        leg.setDepAirportCode("PVG");
        leg.setArrAirportCode("FRA");
        leg.setActype("B77F");
        leg.setStdTimeLc(LocalTime.of(2, 0));
        leg.setStaTimeLc(LocalTime.of(14, 0));
        req.setLegs(List.of(leg));

        assertThatThrownBy(() -> service.saveSchedule(null, req))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("冲突");
    }

    @Test
    void executeSchedulesShouldSkipManualLockedFlightEvenWhenReconstructTrue() {
        FltSchedule sch = new FltSchedule();
        sch.setId(1L);
        sch.setSchType("OWN");
        sch.setCarrierCode("CK");
        sch.setFlightNo("221");
        sch.setDi("I");
        sch.setFlightCategory("C");
        sch.setPlanVoyage("PVG-LAX");
        sch.setPlanStartDate(LocalDate.of(2026, 1, 1));
        sch.setPlanEndDate(LocalDate.of(2026, 12, 31));
        sch.setWeekDays("1234567");
        sch.setValid(1);

        FltScheduleLeg schLeg = new FltScheduleLeg();
        schLeg.setScheduleId(1L);
        schLeg.setLegSeq(1);
        schLeg.setDepAirportCode("PVG");
        schLeg.setArrAirportCode("LAX");
        schLeg.setDi("I");
        schLeg.setActype("B77F");
        schLeg.setStdTimeLc(LocalTime.of(13, 0));
        schLeg.setStaTimeLc(LocalTime.of(8, 30));

        FltDynamicFlight lockedFlight = new FltDynamicFlight();
        lockedFlight.setId(100L);
        lockedFlight.setIsManualLock(1);

        when(scheduleMapper.selectList(any())).thenReturn(List.of(sch));
        when(scheduleLegMapper.selectList(any())).thenReturn(List.of(schLeg));
        when(dynamicFlightMapper.selectOne(any())).thenReturn(lockedFlight);

        FlightSsotDtos.ScheduleExecuteRequest req = new FlightSsotDtos.ScheduleExecuteRequest();
        req.setStartDate(LocalDate.of(2026, 6, 1));
        req.setEndDate(LocalDate.of(2026, 6, 1));
        req.setReconstruct(true);

        FlightSsotDtos.ScheduleExecuteResult res = service.executeSchedules(req);
        assertThat(res.totalNum()).isEqualTo(1);
        assertThat(res.skipNum()).isEqualTo(1);
        assertThat(res.successNum()).isZero();
        assertThat(res.details().get(0).reason()).contains("人工锁定");
    }
}
