package com.omni.flight.planning;

import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltAircraftMaintenance;
import com.omni.flight.entity.FltAirportWorkConfig;
import com.omni.flight.entity.FltCapacityAircraft;
import com.omni.flight.entity.FltCapacityIncomeVersion;
import com.omni.flight.entity.FltSeasonPool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 5 模式网络运力甘特图编排调度引擎与硬约束校验器单元测试。
 *
 * @author Omni-Stack Team
 */
class CapacityPlanningEngineTest {

    private AircraftSlotConstraintChecker checker;
    private CapacityPlanningEngine engine;

    @BeforeEach
    void setUp() {
        checker = new AircraftSlotConstraintChecker();
        engine = new CapacityPlanningEngine(checker);
    }

    @Test
    void constraintChecker_shouldEnforceCurfewCrossMidnightMaintenance3hGapAndDailyHours() {
        FltCapacityAircraft ac = aircraft("B-2076", "77F", 1, 18);

        // 1. 跨午夜宵禁 23:00 ~ 05:00
        FltAirportWorkConfig fraCurfew = new FltAirportWorkConfig();
        fraCurfew.setAirportCode("FRA");
        fraCurfew.setWorkType("CURFEW");
        fraCurfew.setWorkStartTime(LocalTime.of(23, 0));
        fraCurfew.setWorkEndTime(LocalTime.of(5, 0));
        fraCurfew.setValid(1);

        FlightPlanningDtos.GanttFlightItem curfewLeg = ganttLeg(
                "CK211", "PVG", "FRA", "77F",
                LocalDateTime.of(2026, 4, 6, 12, 0),
                LocalDateTime.of(2026, 4, 7, 1, 30));
        curfewLeg.setArrTimeLc(LocalDateTime.of(2026, 4, 7, 1, 30));
        AircraftSlotConstraintChecker.CheckResult curfewRes =
                checker.checkGroupPlacement(ac, false, List.of(curfewLeg), List.of(), List.of(), List.of(fraCurfew));
        assertFalse(curfewRes.valid());
        assertTrue(curfewRes.reason().contains("宵禁"));

        // 2. A/C 检维修窗口冲突
        FltAircraftMaintenance maint = new FltAircraftMaintenance();
        maint.setAcNo("B-2076");
        maint.setMaintenanceType("C");
        maint.setStartTime(LocalDateTime.of(2026, 4, 6, 8, 0));
        maint.setEndTime(LocalDateTime.of(2026, 4, 7, 8, 0));

        FlightPlanningDtos.GanttFlightItem maintLeg = ganttLeg(
                "CK201", "PVG", "LAX", "77F",
                LocalDateTime.of(2026, 4, 6, 10, 0),
                LocalDateTime.of(2026, 4, 6, 20, 0));
        AircraftSlotConstraintChecker.CheckResult maintRes =
                checker.checkGroupPlacement(ac, false, List.of(maintLeg), List.of(), List.of(maint), List.of());
        assertFalse(maintRes.valid());
        assertTrue(maintRes.reason().contains("维修"));

        // 3. 环间过站不足 3 小时
        FlightPlanningDtos.GanttFlightItem existing = ganttLeg(
                "CK202", "LAX", "PVG", "77F",
                LocalDateTime.of(2026, 4, 6, 0, 0),
                LocalDateTime.of(2026, 4, 6, 8, 0));
        FlightPlanningDtos.GanttFlightItem tooClose = ganttLeg(
                "CK203", "PVG", "LAX", "77F",
                LocalDateTime.of(2026, 4, 6, 10, 0), // 仅隔 2 小时
                LocalDateTime.of(2026, 4, 6, 18, 0));
        AircraftSlotConstraintChecker.CheckResult gapRes =
                checker.checkGroupPlacement(ac, false, List.of(tooClose), List.of(existing), List.of(), List.of());
        assertFalse(gapRes.valid());
        assertTrue(gapRes.reason().contains("3 小时"));

        // 4. 每日最大飞行小时上限（已有 8h + 新增 11h10m -> 向上取整 12h，合计 20h > 18h）
        FlightPlanningDtos.GanttFlightItem validGapButOverHours = ganttLeg(
                "CK203", "PVG", "LAX", "77F",
                LocalDateTime.of(2026, 4, 6, 11, 30),
                LocalDateTime.of(2026, 4, 6, 22, 40)); // 11h10m + 8h = 19h10m -> ceil 20h > 18h
        AircraftSlotConstraintChecker.CheckResult hourRes =
                checker.checkGroupPlacement(ac, false, List.of(validGapButOverHours), List.of(existing), List.of(), List.of());
        assertFalse(hourRes.valid());
        assertTrue(hourRes.reason().contains("单日最大飞行小时"));
    }

    @Test
    void schedule_shouldSupportAllFiveModesIncludingPredictVirtualAircraft() {
        List<FltCapacityAircraft> fleet = List.of(
                aircraft("B-2076", "77F", 1, 20),
                aircraft("B-2077", "77F", 2, 20)
        );
        LocalDate mon = LocalDate.of(2026, 4, 6);
        List<FltSeasonPool> pools = List.of(
                pool("G-US-1", "CK201", "77F", "US", mon, "PVG", "LAX",
                        mon.atTime(2, 0), mon.atTime(10, 0)),
                pool("G-US-1", "CK202", "77F", "US", mon, "LAX", "PVG",
                        mon.atTime(12, 0), mon.atTime(20, 0)),
                pool("G-EU-1", "CK211", "77F", "EU", mon, "PVG", "FRA",
                        mon.atTime(3, 0), mon.atTime(11, 0)),
                pool("G-EU-1", "CK212", "77F", "EU", mon, "FRA", "PVG",
                        mon.atTime(13, 0), mon.atTime(21, 0)),
                pool("G-CN-1", "CK301", "77F", "CN", mon, "PVG", "CAN",
                        mon.atTime(4, 0), mon.atTime(8, 0))
        );

        // Mode 1: BASIC_GREEDY
        FlightPlanningDtos.CapacityScheduleResultVO greedy = engine.schedule(
                req("BASIC_GREEDY", "WEEKLY", mon, mon.plusDays(6), 0),
                fleet, pools, List.of(), List.of(), null);
        assertEquals(3, greedy.totalGroups());
        assertEquals(2, greedy.assignedGroups());
        assertEquals(1, greedy.unassignedGroups());

        // Mode 2: ROUTE_PRIORITY (US/EU 优先，CN 留待未分配)
        FlightPlanningDtos.CapacityScheduleResultVO routePrio = engine.schedule(
                req("ROUTE_PRIORITY", "WEEKLY", mon, mon.plusDays(6), 0),
                fleet, pools, List.of(), List.of(), null);
        assertEquals(2, routePrio.assignedGroups());
        assertEquals(1, routePrio.unassignedGroups());
        assertEquals("CN", routePrio.unassignedFlights().get(0).getRegionCode());

        // Mode 3: WEEKLY_PREDICT + 1 架虚拟飞机 -> 全部 3 组完成排班
        FlightPlanningDtos.CapacityScheduleResultVO predict = engine.schedule(
                req("WEEKLY_PREDICT", "WEEKLY", mon, mon.plusDays(6), 1),
                fleet, pools, List.of(), List.of(), null);
        assertEquals(3, predict.assignedGroups());
        assertEquals(0, predict.unassignedGroups());
        assertTrue(predict.aircraftRows().stream().anyMatch(FlightPlanningDtos.GanttAircraftRowVO::virtualAircraft));

        // Mode 4: YEAR_TARGET（只放行 CK201=1 班）
        FltCapacityIncomeVersion income = new FltCapacityIncomeVersion();
        income.setPlanYear(2026);
        income.setRoutesForecastJson("[{\"flightNo\":\"CK201\",\"weeklyTarget\":1}]");
        FlightPlanningDtos.CapacityScheduleResultVO yearTarget = engine.schedule(
                req("YEAR_TARGET", "WEEKLY", mon, mon.plusDays(6), 0),
                fleet, pools, List.of(), List.of(), income);
        assertEquals(1, yearTarget.totalGroups());
        assertEquals(1, yearTarget.assignedGroups());

        // Mode 5: MONTHLY_ROLLING
        FlightPlanningDtos.CapacityScheduleResultVO monthly = engine.schedule(
                req("MONTHLY_ROLLING", "MONTHLY", mon, mon.plusDays(27), 0),
                fleet, pools, List.of(), List.of(), null);
        assertEquals("MONTHLY_ROLLING", monthly.scheduleMode());
        assertEquals(2, monthly.assignedGroups());
    }

    private FltCapacityAircraft aircraft(String acNo, String acType, int prio, int maxHours) {
        FltCapacityAircraft a = new FltCapacityAircraft();
        a.setAcNo(acNo);
        a.setAcType(acType);
        a.setPlanPriority(prio);
        a.setIsValid(1);
        a.setMaxDayHours(maxHours);
        a.setDefaultAirport("PVG");
        return a;
    }

    private FlightPlanningDtos.GanttFlightItem ganttLeg(String flt, String dep, String arr, String acType,
                                                        LocalDateTime depBj, LocalDateTime arrBj) {
        FlightPlanningDtos.GanttFlightItem item = new FlightPlanningDtos.GanttFlightItem();
        item.setCarrierCode(flt.substring(0, 2));
        item.setFlightNo(flt.substring(2));
        item.setDepAirportCode(dep);
        item.setArrAirportCode(arr);
        item.setAcType(acType);
        item.setFlightDate(depBj.toLocalDate());
        item.setFlightSegDate(depBj.toLocalDate());
        item.setDepTimeBj(depBj);
        item.setArrTimeBj(arrBj);
        item.setDepTimeLc(depBj);
        item.setArrTimeLc(arrBj);
        return item;
    }

    private FltSeasonPool pool(String groupKey, String flt, String acType, String region, LocalDate date,
                               String dep, String arr, LocalDateTime depBj, LocalDateTime arrBj) {
        FltSeasonPool p = new FltSeasonPool();
        p.setPoolPlanGroupKey(groupKey);
        p.setCarrierCode(flt.substring(0, 2));
        p.setFlightNo(flt.substring(2));
        p.setActype(acType);
        p.setRegionCode(region);
        p.setFlightDate(date);
        p.setFlightSegDate(date);
        p.setDepAirportCode(dep);
        p.setArrAirportCode(arr);
        p.setDepTimeBj(depBj);
        p.setArrTimeBj(arrBj);
        p.setDepTimeLc(depBj);
        p.setArrTimeLc(arrBj);
        p.setDepTimeUtc(depBj.minusHours(8));
        p.setArrTimeUtc(arrBj.minusHours(8));
        p.setDri("I");
        return p;
    }

    private FlightPlanningDtos.CapacityScheduleRequest req(String mode, String planType,
                                                           LocalDate start, LocalDate end, int virtualNum) {
        FlightPlanningDtos.CapacityScheduleRequest r = new FlightPlanningDtos.CapacityScheduleRequest();
        r.setFlightSession("S26");
        r.setPlanType(planType);
        r.setScheduleMode(mode);
        r.setStartDate(start);
        r.setEndDate(end);
        r.setPredictVirtualAircraftNum(virtualNum);
        return r;
    }
}
