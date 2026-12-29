package com.omni.flight.service.impl;

import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltCapacityAircraft;
import com.omni.flight.entity.FltCapacityPlan;
import com.omni.flight.entity.FltCapacityPlanFlight;
import com.omni.flight.entity.FltCapacityPublishFlight;
import com.omni.flight.entity.FltCapacityPublishFlightId;
import com.omni.flight.mapper.FltAircraftMaintenanceMapper;
import com.omni.flight.mapper.FltAirportWorkConfigMapper;
import com.omni.flight.mapper.FltCapacityAircraftMapper;
import com.omni.flight.mapper.FltCapacityIncomeVersionMapper;
import com.omni.flight.mapper.FltCapacityPlanFlightMapper;
import com.omni.flight.mapper.FltCapacityPlanMaintenanceMapper;
import com.omni.flight.mapper.FltCapacityPlanMapper;
import com.omni.flight.mapper.FltCapacityPublishFlightIdMapper;
import com.omni.flight.mapper.FltCapacityPublishFlightMapper;
import com.omni.flight.mapper.FltSeasonPoolMapper;
import com.omni.flight.planning.AircraftSlotConstraintChecker;
import com.omni.flight.planning.CapacityPlanningEngine;
import com.omni.flight.service.FlightIngestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 网络运力编排计划保存、发布 diff（TIME/RECOVER/CANCEL + 持久 flight_id_wb）与 ZIP 导出单元测试。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class FlightCapacityPlanServiceImplTest {

    @Mock private FltCapacityAircraftMapper aircraftMapper;
    @Mock private FltAircraftMaintenanceMapper maintenanceMapper;
    @Mock private FltAirportWorkConfigMapper workConfigMapper;
    @Mock private FltCapacityIncomeVersionMapper incomeVersionMapper;
    @Mock private FltSeasonPoolMapper poolMapper;
    @Mock private FltCapacityPlanMapper planMapper;
    @Mock private FltCapacityPlanFlightMapper planFlightMapper;
    @Mock private FltCapacityPlanMaintenanceMapper planMaintMapper;
    @Mock private FltCapacityPublishFlightMapper publishFlightMapper;
    @Mock private FltCapacityPublishFlightIdMapper publishFlightIdMapper;
    @Mock private CapacityPlanningEngine planningEngine;
    @Spy private AircraftSlotConstraintChecker constraintChecker = new AircraftSlotConstraintChecker();
    @Mock private FlightIngestService flightIngestService;
    @Mock private ReliableMessageRelay reliableMessageRelay;

    @InjectMocks
    private FlightCapacityPlanServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void publishPlan_shouldDetectTimeAdjustAndCancelAndReuseFlightIdWb() {
        FltCapacityPlan plan = new FltCapacityPlan();
        plan.setId(50L);
        plan.setTenantId(1L);
        plan.setPlanNo("W20260406");
        plan.setPlanName("4月首周运力计划");
        plan.setPlanType("WEEKLY");
        plan.setPlanSeason("S26");
        plan.setPlanVersion(1);
        plan.setPlanStartDate(LocalDate.of(2026, 4, 6));
        plan.setPlanEndDate(LocalDate.of(2026, 4, 12));
        when(planMapper.selectById(50L)).thenReturn(plan);

        // 本版计划保留 CK201（改时刻），取消 CK211
        FltCapacityPlanFlight cur201 = new FltCapacityPlanFlight();
        cur201.setPlanId(50L);
        cur201.setAcNo("B-2076");
        cur201.setAcType("77F");
        cur201.setCarrierCode("CK");
        cur201.setFlightNo("201");
        cur201.setFlightDate(LocalDate.of(2026, 4, 6));
        cur201.setFlightSegDate(LocalDate.of(2026, 4, 6));
        cur201.setDepAirportCode("PVG");
        cur201.setArrAirportCode("LAX");
        cur201.setDepTimeBj(LocalDateTime.of(2026, 4, 6, 11, 0)); // 原 10:00 -> TIME
        cur201.setArrTimeBj(LocalDateTime.of(2026, 4, 6, 23, 0));
        cur201.setDepTimeUtc(LocalDateTime.of(2026, 4, 6, 3, 0));
        cur201.setArrTimeUtc(LocalDateTime.of(2026, 4, 6, 15, 0));
        cur201.setDepTimeLc(cur201.getDepTimeBj());
        cur201.setArrTimeLc(cur201.getArrTimeBj());
        cur201.setSerialNo(1);
        when(planFlightMapper.selectList(any())).thenReturn(List.of(cur201));

        FltCapacityPlan prevPlan = new FltCapacityPlan();
        prevPlan.setId(49L);
        prevPlan.setPlanVersion(1);
        prevPlan.setIsPublish("Y");
        when(planMapper.selectOne(any())).thenReturn(prevPlan);

        // 上一版已发布包含 CK201(10:00) 和 CK211(PVG->FRA)
        FltCapacityPublishFlight prev201 = new FltCapacityPublishFlight();
        prev201.setFlightIdWb(200000001L);
        prev201.setPublishCount(1);
        prev201.setCarrierCode("CK");
        prev201.setFlightNo("201");
        prev201.setFlightDate(LocalDate.of(2026, 4, 6));
        prev201.setDepAirportCode("PVG");
        prev201.setArrAirportCode("LAX");
        prev201.setDepTimeBj(LocalDateTime.of(2026, 4, 6, 10, 0));
        prev201.setArrTimeBj(LocalDateTime.of(2026, 4, 6, 22, 0));
        prev201.setAdjustType("TIME");

        FltCapacityPublishFlight prev211 = new FltCapacityPublishFlight();
        prev211.setFlightIdWb(200000002L);
        prev211.setPublishCount(1);
        prev211.setCarrierCode("CK");
        prev211.setFlightNo("211");
        prev211.setFlightDate(LocalDate.of(2026, 4, 6));
        prev211.setDepAirportCode("PVG");
        prev211.setArrAirportCode("FRA");
        prev211.setDepTimeBj(LocalDateTime.of(2026, 4, 6, 14, 0));
        prev211.setArrTimeBj(LocalDateTime.of(2026, 4, 7, 1, 0));
        prev211.setAdjustType("TIME");

        when(publishFlightMapper.selectList(any())).thenReturn(List.of(prev201, prev211));
        FltCapacityPublishFlightId idMap201 = new FltCapacityPublishFlightId();
        idMap201.setFlightIdWb(200000001L);
        when(publishFlightIdMapper.selectOne(any())).thenReturn(idMap201);

        FlightPlanningDtos.CapacityPlanPublishResultVO res = service.publishPlan(50L, false);
        assertEquals(2, res.planVersion());
        assertEquals(1, res.timeAdjustedCount());
        assertEquals(1, res.cancelledCount());
        assertEquals(0, res.recoveredCount());

        ArgumentCaptor<FltCapacityPublishFlight> pubCaptor = ArgumentCaptor.forClass(FltCapacityPublishFlight.class);
        verify(publishFlightMapper, atLeastOnce()).insert(pubCaptor.capture());
        List<FltCapacityPublishFlight> inserted = pubCaptor.getAllValues();
        assertTrue(inserted.stream().anyMatch(f -> "201".equals(f.getFlightNo())
                && Long.valueOf(200000001L).equals(f.getFlightIdWb())
                && "TIME".equals(f.getAdjustType())));
        assertTrue(inserted.stream().anyMatch(f -> "211".equals(f.getFlightNo())
                && "CANCEL".equals(f.getAdjustType())));
        verify(reliableMessageRelay).send(eq(FlightDynamicServiceImpl.FLIGHT_DOMAIN_BINDING), any(), eq(1L), any());
    }

    @Test
    void exportPlanZip_shouldContainThreeCsvFiles() throws Exception {
        FltCapacityPlan plan = new FltCapacityPlan();
        plan.setId(60L);
        plan.setPlanNo("W20260406");
        plan.setPlanVersion(2);
        when(planMapper.selectById(60L)).thenReturn(plan);

        FltCapacityPlanFlight f = new FltCapacityPlanFlight();
        f.setAcNo("B-2076");
        f.setAcType("77F");
        f.setCarrierCode("CK");
        f.setFlightNo("201");
        f.setFlightDate(LocalDate.of(2026, 4, 6));
        f.setDepAirportCode("PVG");
        f.setArrAirportCode("LAX");
        f.setDepTimeBj(LocalDateTime.of(2026, 4, 6, 10, 0));
        f.setArrTimeBj(LocalDateTime.of(2026, 4, 6, 22, 0));
        f.setDepTimeUtc(LocalDateTime.of(2026, 4, 6, 2, 0));
        f.setArrTimeUtc(LocalDateTime.of(2026, 4, 6, 14, 0));
        when(planFlightMapper.selectList(any())).thenReturn(List.of(f));

        byte[] zipBytes = service.exportPlanZip(60L);
        List<String> names = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                names.add(entry.getName());
            }
        }
        assertEquals(3, names.size());
        assertTrue(names.stream().anyMatch(n -> n.contains("BJ-schedule")));
        assertTrue(names.stream().anyMatch(n -> n.contains("UTC-schedule")));
        assertTrue(names.stream().anyMatch(n -> n.contains("aircraft-connect")));
    }

    @Test
    void validateDrag_shouldRejectConflictOnTargetAircraft() {
        FltCapacityAircraft ac = new FltCapacityAircraft();
        ac.setAcNo("B-2076");
        ac.setAcType("77F");
        ac.setMaxDayHours(18);
        when(aircraftMapper.selectOne(any())).thenReturn(ac);
        when(maintenanceMapper.selectList(any())).thenReturn(List.of());
        when(workConfigMapper.selectList(any())).thenReturn(List.of());

        FlightPlanningDtos.GanttFlightItem mismatch = new FlightPlanningDtos.GanttFlightItem();
        mismatch.setAcType("74F");
        mismatch.setDepAirportCode("PVG");
        mismatch.setArrAirportCode("LAX");
        mismatch.setDepTimeBj(LocalDateTime.of(2026, 4, 6, 10, 0));
        mismatch.setArrTimeBj(LocalDateTime.of(2026, 4, 6, 20, 0));

        FlightPlanningDtos.DragValidateRequest req = new FlightPlanningDtos.DragValidateRequest();
        req.setTargetAcNo("B-2076");
        req.setGroupLegs(List.of(mismatch));
        req.setExistingAircraftFlights(List.of());

        FlightPlanningDtos.DragValidateResultVO res = service.validateDrag(req);
        assertEquals(false, res.valid());
        assertTrue(res.conflictReason().contains("机型不匹配"));
    }
}
