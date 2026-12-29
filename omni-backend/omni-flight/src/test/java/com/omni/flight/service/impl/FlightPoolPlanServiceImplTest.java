package com.omni.flight.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltLoopRoute;
import com.omni.flight.entity.FltSeasonAirportScr;
import com.omni.flight.entity.FltSeasonAirportScrVersion;
import com.omni.flight.entity.FltSeasonApply;
import com.omni.flight.entity.FltSeasonFlightTime;
import com.omni.flight.entity.FltSeasonFlightTimeDetail;
import com.omni.flight.entity.FltSeasonPool;
import com.omni.flight.entity.FltSeasonPoolPlan;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltLoopRouteMapper;
import com.omni.flight.mapper.FltSeasonAirportScrMapper;
import com.omni.flight.mapper.FltSeasonAirportScrVersionMapper;
import com.omni.flight.mapper.FltSeasonApplyMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeDetailMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeMapper;
import com.omni.flight.mapper.FltSeasonPoolMapper;
import com.omni.flight.mapper.FltSeasonPoolPlanMapper;
import com.omni.flight.mapper.FltSeasonPoolStatisMapper;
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
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 闭环航线与航季运力池计划服务单元测试。
 *
 * @author Omni-Stack Team
 */
@ExtendWith(MockitoExtension.class)
class FlightPoolPlanServiceImplTest {

    @Mock private FltLoopRouteMapper loopRouteMapper;
    @Mock private FltSeasonPoolPlanMapper poolPlanMapper;
    @Mock private FltSeasonPoolMapper poolMapper;
    @Mock private FltSeasonPoolStatisMapper poolStatisMapper;
    @Mock private FltSeasonApplyMapper seasonApplyMapper;
    @Mock private FltSeasonFlightTimeMapper domesticTimeMapper;
    @Mock private FltSeasonFlightTimeDetailMapper domesticDetailMapper;
    @Mock private FltSeasonAirportScrMapper airportScrMapper;
    @Mock private FltSeasonAirportScrVersionMapper scrVersionMapper;
    @Mock private FltAirportMapper airportMapper;
    @Mock private FlightTimeZoneService timeZoneService;

    @InjectMocks
    private FlightPoolPlanServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void saveLoopRoute_shouldRejectOpenLoopOrLessThanTwoLegs() {
        FlightPlanningDtos.LoopRouteSaveRequest openReq = new FlightPlanningDtos.LoopRouteSaveRequest();
        openReq.setFlightSession("S26");
        openReq.setLoopCode("PVG-LAX-NRT");
        openReq.setStartDate(LocalDate.of(2026, 4, 1));
        openReq.setLegs(List.of(
                leg("CK201", "PVG", "LAX", "135"),
                leg("CK202", "LAX", "NRT", "246")
        ));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.saveLoopRoute(null, openReq));
        assertTrue(ex.getMessage().contains("闭合"));

        FlightPlanningDtos.LoopRouteSaveRequest singleReq = new FlightPlanningDtos.LoopRouteSaveRequest();
        singleReq.setFlightSession("S26");
        singleReq.setLoopCode("SINGLE");
        singleReq.setStartDate(LocalDate.of(2026, 4, 1));
        singleReq.setLegs(List.of(leg("CK201", "PVG", "PVG", "1")));
        assertThrows(BusinessException.class, () -> service.saveLoopRoute(null, singleReq));
    }

    @Test
    void saveLoopRoute_shouldAcceptValidClosedLoop() {
        FlightPlanningDtos.LoopRouteSaveRequest req = new FlightPlanningDtos.LoopRouteSaveRequest();
        req.setFlightSession("S26");
        req.setLoopCode("PVG-LAX-PVG");
        req.setRegionCode("US");
        req.setStartDate(LocalDate.of(2026, 4, 1));
        req.setLegs(List.of(
                leg("CK201", "PVG", "LAX", "135"),
                leg("CK202", "LAX", "PVG", "246")
        ));
        doAnswer(inv -> {
            FltLoopRoute r = inv.getArgument(0);
            r.setId(10L);
            return 1;
        }).when(loopRouteMapper).insert(any(FltLoopRoute.class));

        FltLoopRoute saved = service.saveLoopRoute(null, req);
        assertEquals(10L, saved.getId());
        assertEquals("CK201", saved.getFirstFlightNo());
        assertEquals("US", saved.getRegionCode());
    }

    @Test
    void savePoolPlan_shouldMarkWarnWhenTrafficRightOrSalSlotMismatchAndExpandDailyPools() {
        FlightPlanningDtos.PoolPlanSaveRequest req = new FlightPlanningDtos.PoolPlanSaveRequest();
        req.setFlightSession("S26");
        req.setFlightCarrierNo("CK201");
        req.setActype("77F");
        req.setRegionCode("US");
        req.setFltWeekBj("135");
        req.setDri("I");
        req.setStartDate(LocalDate.of(2026, 4, 6)); // 周一
        req.setEndDate(LocalDate.of(2026, 4, 12));  // 周日 -> 1,3,5 共 3 天

        FlightPlanningDtos.PoolStopLegInput stop = new FlightPlanningDtos.PoolStopLegInput();
        stop.setDepAirport("PVG");
        stop.setArrAirport("LAX");
        stop.setDepTimeBj(LocalTime.of(10, 0));
        stop.setArrTimeBj(LocalTime.of(22, 0));
        req.setStops(List.of(stop));

        FltAirport pvg = new FltAirport();
        pvg.setAirportCode("PVG");
        pvg.setDi("D");
        FltAirport lax = new FltAirport();
        lax.setAirportCode("LAX");
        lax.setDi("I");
        when(airportMapper.selectOne(any())).thenReturn(pvg, lax);

        // 航权缺失 + 国际 SAL 时刻不一致 -> 触发告警
        when(seasonApplyMapper.selectList(any())).thenReturn(List.of());
        when(domesticTimeMapper.selectList(any())).thenReturn(List.of());
        when(scrVersionMapper.selectOne(any())).thenReturn(null);
        FltSeasonAirportScr mismatchSal = new FltSeasonAirportScr();
        mismatchSal.setScrAirport("LAX");
        mismatchSal.setFirstFltNo("CK201");
        mismatchSal.setArrTimeBj(LocalTime.of(21, 30)); // 计划 22:00 != SAL 21:30
        when(airportScrMapper.selectList(any())).thenReturn(List.of(mismatchSal));
        when(timeZoneService.utcToLc(any(), any())).thenAnswer(inv -> (LocalDateTime) inv.getArgument(1));

        doAnswer(inv -> {
            FltSeasonPoolPlan p = inv.getArgument(0);
            p.setId(100L);
            return 1;
        }).when(poolPlanMapper).insert(any(FltSeasonPoolPlan.class));
        when(poolPlanMapper.selectById(100L)).thenAnswer(inv -> {
            FltSeasonPoolPlan p = new FltSeasonPoolPlan();
            p.setId(100L);
            p.setTenantId(1L);
            p.setFlightSession("S26");
            p.setFlightCarrierNo("CK201");
            p.setActype("77F");
            p.setRegionCode("US");
            p.setFltWeekBj("135");
            p.setDri("I");
            p.setFltRoute("PVG-LAX");
            p.setStartDate(req.getStartDate());
            p.setEndDate(req.getEndDate());
            p.setStopsJson("[{\"depAirport\":\"PVG\",\"arrAirport\":\"LAX\",\"depTimeBj\":\"10:00:00\",\"arrTimeBj\":\"22:00:00\",\"depDayOffset\":0,\"arrDayOffset\":0}]");
            return p;
        });

        FltSeasonPoolPlan plan = service.savePoolPlan(null, req);
        assertEquals("Y", plan.getIsImportWarn());
        assertNotNull(plan.getWarnRemark());
        assertTrue(plan.getWarnRemark().contains("航权"));
        assertTrue(plan.getWarnRemark().contains("SAL"));

        ArgumentCaptor<FltSeasonPool> poolCaptor = ArgumentCaptor.forClass(FltSeasonPool.class);
        verify(poolMapper, atLeastOnce()).insert(poolCaptor.capture());
        assertEquals(3, poolCaptor.getAllValues().size());
    }

    @Test
    void savePoolPlan_shouldPassValidationWhenRightsAndDomesticAndSalSlotsMatch() {
        FlightPlanningDtos.PoolPlanSaveRequest req = new FlightPlanningDtos.PoolPlanSaveRequest();
        req.setFlightSession("S26");
        req.setFlightCarrierNo("CK201");
        req.setActype("77F");
        req.setRegionCode("US");
        req.setFltWeekBj("1");
        req.setDri("I");
        req.setStartDate(LocalDate.of(2026, 4, 6));
        req.setEndDate(LocalDate.of(2026, 4, 6));

        FlightPlanningDtos.PoolStopLegInput stop = new FlightPlanningDtos.PoolStopLegInput();
        stop.setDepAirport("PVG");
        stop.setArrAirport("LAX");
        stop.setDepTimeBj(LocalTime.of(10, 0));
        stop.setArrTimeBj(LocalTime.of(22, 0));
        req.setStops(List.of(stop));

        FltAirport pvg = new FltAirport();
        pvg.setAirportCode("PVG");
        pvg.setDi("D");
        FltAirport lax = new FltAirport();
        lax.setAirportCode("LAX");
        lax.setDi("I");
        when(airportMapper.selectOne(any())).thenReturn(pvg, lax);

        FltSeasonApply apply = new FltSeasonApply();
        apply.setDepFlightNo("CK201");
        apply.setDepFlightWeek("135");
        when(seasonApplyMapper.selectList(any())).thenReturn(List.of(apply));

        FltSeasonFlightTime dom = new FltSeasonFlightTime();
        dom.setId(5L);
        when(domesticTimeMapper.selectList(any())).thenReturn(List.of(dom));
        FltSeasonFlightTimeDetail detail = new FltSeasonFlightTimeDetail();
        detail.setDepAirportCode("PVG");
        detail.setStdTimeBjs(LocalTime.of(9, 30)); // 国内站允许 plan >= source
        when(domesticDetailMapper.selectList(any())).thenReturn(List.of(detail));

        FltSeasonAirportScrVersion ver = new FltSeasonAirportScrVersion();
        ver.setId(9L);
        ver.setVersionNo("S26SAL04061000");
        when(scrVersionMapper.selectOne(any())).thenReturn(ver);
        FltSeasonAirportScr scr = new FltSeasonAirportScr();
        scr.setScrAirport("LAX");
        scr.setFirstFltNo("CK201");
        scr.setArrTimeBj(LocalTime.of(22, 0)); // 国际站要求精确相等
        when(airportScrMapper.selectList(any())).thenReturn(List.of(scr));
        when(timeZoneService.utcToLc(any(), any())).thenAnswer(inv -> (LocalDateTime) inv.getArgument(1));

        doAnswer(inv -> {
            FltSeasonPoolPlan p = inv.getArgument(0);
            p.setId(101L);
            return 1;
        }).when(poolPlanMapper).insert(any(FltSeasonPoolPlan.class));
        when(poolPlanMapper.selectById(101L)).thenAnswer(inv -> {
            FltSeasonPoolPlan p = new FltSeasonPoolPlan();
            p.setId(101L);
            p.setTenantId(1L);
            p.setFlightSession("S26");
            p.setFlightCarrierNo("CK201");
            p.setActype("77F");
            p.setRegionCode("US");
            p.setFltWeekBj("1");
            p.setDri("I");
            p.setFltRoute("PVG-LAX");
            p.setStartDate(req.getStartDate());
            p.setEndDate(req.getEndDate());
            p.setStopsJson("[{\"depAirport\":\"PVG\",\"arrAirport\":\"LAX\",\"depTimeBj\":\"10:00:00\",\"arrTimeBj\":\"22:00:00\",\"depDayOffset\":0,\"arrDayOffset\":0}]");
            return p;
        });

        FltSeasonPoolPlan plan = service.savePoolPlan(null, req);
        assertEquals("N", plan.getIsImportWarn());
    }

    private FlightPlanningDtos.LoopLegItem leg(String flt, String dep, String arr, String wk) {
        FlightPlanningDtos.LoopLegItem item = new FlightPlanningDtos.LoopLegItem();
        item.setFlightNo(flt);
        item.setDepAirport(dep);
        item.setArrAirport(arr);
        item.setFltWeek(wk);
        return item;
    }
}
