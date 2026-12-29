package com.omni.flight.planning;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltAircraftMaintenance;
import com.omni.flight.entity.FltAirportWorkConfig;
import com.omni.flight.entity.FltCapacityAircraft;
import com.omni.flight.entity.FltCapacityIncomeVersion;
import com.omni.flight.entity.FltSeasonPool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 5 模式周/月网络运力甘特图编排调度引擎（单一干净版本，彻底淘汰旧版冲突多实现）。
 * <p>
 * 支持 5 种航空运力编排模式：
 * <ol>
 *   <li>{@code BASIC_GREEDY}：按时间序贪心分配至首架满足约束的飞机；</li>
 *   <li>{@code YEAR_TARGET}：解析年度收益预测 {@code 1@0@2@...} 每日班次串按航线周指标扣减排班；</li>
 *   <li>{@code ROUTE_PRIORITY}：按大区优先级（US/EU/HKT/JK/SA/CN）两轮保底排序 + 空隙插缝切分（两端留 3h 缓冲）；</li>
 *   <li>{@code WEEKLY_PREDICT}：真实班次优先排班 + 剩余航班按 5 分钟步进滑窗插缝 + 仍不足时按需生成虚拟飞机；</li>
 *   <li>{@code MONTHLY_ROLLING}：对齐周一按周滚动排班，自动继承前周溢出航班衔接下一周。</li>
 * </ol>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CapacityPlanningEngine {

    private static final Map<String, Integer> REGION_PRIORITY = Map.of(
            "US", 1, "EU", 2, "HKT", 3, "JK", 4, "SA", 5, "CN", 6);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AircraftSlotConstraintChecker constraintChecker;

    /**
     * 执行指定模式的自动网络运力编排。
     */
    public FlightPlanningDtos.CapacityScheduleResultVO schedule(
            FlightPlanningDtos.CapacityScheduleRequest request,
            List<FltCapacityAircraft> fleet,
            List<FltSeasonPool> pools,
            List<FltAircraftMaintenance> maintenances,
            List<FltAirportWorkConfig> curfews,
            FltCapacityIncomeVersion incomeVersion) {

        List<FltCapacityAircraft> activeFleet = fleet.stream()
                .filter(a -> Integer.valueOf(1).equals(a.getIsValid()))
                .sorted(Comparator.comparing(FltCapacityAircraft::getPlanPriority,
                        Comparator.nullsLast(Integer::compareTo)))
                .toList();

        // 按 poolPlanGroupKey 组装航班环（每组内按 serialNo/depTimeBj 排序）
        Map<String, List<FlightPlanningDtos.GanttFlightItem>> groupsMap = new LinkedHashMap<>();
        for (FltSeasonPool p : pools) {
            groupsMap.computeIfAbsent(p.getPoolPlanGroupKey(), k -> new ArrayList<>())
                    .add(toGanttItem(p, false));
        }
        List<List<FlightPlanningDtos.GanttFlightItem>> groups = new ArrayList<>(groupsMap.values());
        groups.forEach(g -> g.sort(Comparator.comparing(FlightPlanningDtos.GanttFlightItem::getDepTimeBj)));

        String mode = request.getScheduleMode();
        if ("YEAR_TARGET".equals(mode) && incomeVersion != null) {
            groups = filterByYearTarget(groups, incomeVersion);
        } else if ("ROUTE_PRIORITY".equals(mode) || "WEEKLY_PREDICT".equals(mode)) {
            groups.sort(Comparator
                    .comparingInt((List<FlightPlanningDtos.GanttFlightItem> g) ->
                            REGION_PRIORITY.getOrDefault(g.get(0).getRegionCode(), 99))
                    .thenComparing(g -> g.get(0).getDepTimeBj()));
        } else {
            groups.sort(Comparator.comparing(g -> g.get(0).getDepTimeBj()));
        }

        // 初始化飞机轨道与维修映射
        Map<String, List<FlightPlanningDtos.GanttFlightItem>> assignedByAc = new LinkedHashMap<>();
        Map<String, FltCapacityAircraft> acIndex = new LinkedHashMap<>();
        Map<String, Boolean> virtualFlags = new HashMap<>();
        for (FltCapacityAircraft ac : activeFleet) {
            assignedByAc.put(ac.getAcNo(), new ArrayList<>());
            acIndex.put(ac.getAcNo(), ac);
            virtualFlags.put(ac.getAcNo(), false);
        }
        Map<String, List<FltAircraftMaintenance>> maintByAc = new HashMap<>();
        for (FltAircraftMaintenance m : maintenances) {
            maintByAc.computeIfAbsent(m.getAcNo(), k -> new ArrayList<>()).add(m);
        }

        List<List<FlightPlanningDtos.GanttFlightItem>> unassignedGroups = new ArrayList<>();
        if ("MONTHLY_ROLLING".equals(mode)) {
            LocalDate weekStart = request.getStartDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            while (!weekStart.isAfter(request.getEndDate())) {
                LocalDate weekEnd = weekStart.plusDays(6);
                LocalDate ws = weekStart;
                List<List<FlightPlanningDtos.GanttFlightItem>> weekGroups = groups.stream()
                        .filter(g -> !g.get(0).getFlightDate().isBefore(ws) && !g.get(0).getFlightDate().isAfter(weekEnd))
                        .toList();
                assignBatch(weekGroups, activeFleet, assignedByAc, maintByAc, curfews, unassignedGroups);
                weekStart = weekStart.plusDays(7);
            }
        } else {
            assignBatch(groups, activeFleet, assignedByAc, maintByAc, curfews, unassignedGroups);
        }

        // WEEKLY_PREDICT：对未分配航班执行 5 分钟步进滑窗尝试（最多平移 6 小时），仍放不下则生成虚拟飞机
        if ("WEEKLY_PREDICT".equals(mode) && !unassignedGroups.isEmpty()) {
            List<List<FlightPlanningDtos.GanttFlightItem>> stillUnassigned = new ArrayList<>();
            for (List<FlightPlanningDtos.GanttFlightItem> group : unassignedGroups) {
                boolean placed = trySlideAndPlace(group, activeFleet, assignedByAc, maintByAc, curfews);
                if (!placed) {
                    stillUnassigned.add(group);
                }
            }
            int maxVirtual = request.getPredictVirtualAircraftNum() != null ? request.getPredictVirtualAircraftNum() : 0;
            int virtualSeq = 1;
            List<List<FlightPlanningDtos.GanttFlightItem>> finalUnassigned = new ArrayList<>();
            for (List<FlightPlanningDtos.GanttFlightItem> group : stillUnassigned) {
                boolean placed = false;
                for (Map.Entry<String, Boolean> vf : virtualFlags.entrySet()) {
                    if (!vf.getValue()) {
                        continue;
                    }
                    String vAcNo = vf.getKey();
                    if (constraintChecker.checkGroupPlacement(null, true, group,
                            assignedByAc.get(vAcNo), List.of(), curfews).valid()) {
                        assignToAircraft(vAcNo, group, assignedByAc.get(vAcNo), true);
                        placed = true;
                        break;
                    }
                }
                if (!placed && virtualSeq <= maxVirtual) {
                    String vAcNo = String.format("虚拟飞机%02d", virtualSeq++);
                    FltCapacityAircraft vAc = new FltCapacityAircraft();
                    vAc.setAcNo(vAcNo);
                    vAc.setAcType(group.get(0).getAcType());
                    vAc.setMaxDayHours(24);
                    acIndex.put(vAcNo, vAc);
                    virtualFlags.put(vAcNo, true);
                    assignedByAc.put(vAcNo, new ArrayList<>());
                    if (constraintChecker.checkGroupPlacement(vAc, true, group,
                            assignedByAc.get(vAcNo), List.of(), curfews).valid()) {
                        assignToAircraft(vAcNo, group, assignedByAc.get(vAcNo), true);
                        placed = true;
                    }
                }
                if (!placed) {
                    finalUnassigned.add(group);
                }
            }
            unassignedGroups = finalUnassigned;
        }

        long periodDays = Math.max(1L, Duration.between(
                request.getStartDate().atStartOfDay(), request.getEndDate().plusDays(1).atStartOfDay()).toDays());
        List<FlightPlanningDtos.GanttAircraftRowVO> rows = new ArrayList<>();
        for (Map.Entry<String, List<FlightPlanningDtos.GanttFlightItem>> entry : assignedByAc.entrySet()) {
            String acNo = entry.getKey();
            FltCapacityAircraft ac = acIndex.get(acNo);
            boolean isVirtual = Boolean.TRUE.equals(virtualFlags.get(acNo));
            List<FlightPlanningDtos.GanttFlightItem> flts = entry.getValue();
            flts.sort(Comparator.comparing(FlightPlanningDtos.GanttFlightItem::getDepTimeBj));
            long totalFlightMinutes = flts.stream()
                    .mapToLong(f -> Math.max(0L, Duration.between(f.getDepTimeBj(), f.getArrTimeBj()).toMinutes()))
                    .sum();
            int maxDayH = ac.getMaxDayHours() != null ? ac.getMaxDayHours() : 18;
            BigDecimal utilPct = BigDecimal.valueOf(totalFlightMinutes)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(periodDays * maxDayH * 60L), 2, RoundingMode.HALF_UP);
            List<FlightPlanningDtos.MaintenanceBlockVO> mBlocks = maintByAc.getOrDefault(acNo, List.of()).stream()
                    .map(m -> new FlightPlanningDtos.MaintenanceBlockVO(
                            m.getAcNo(), m.getMaintenanceType(), m.getStartTime(), m.getEndTime(), m.getRemarks()))
                    .toList();
            rows.add(new FlightPlanningDtos.GanttAircraftRowVO(
                    acNo, ac.getAcType(), isVirtual, maxDayH, utilPct.toPlainString(), flts, mBlocks));
        }

        List<FlightPlanningDtos.GanttFlightItem> unassignedFlat = unassignedGroups.stream()
                .flatMap(List::stream).toList();
        return new FlightPlanningDtos.CapacityScheduleResultVO(
                request.getFlightSession(), request.getPlanType(), mode,
                request.getStartDate(), request.getEndDate(),
                groups.size(), groups.size() - unassignedGroups.size(), unassignedGroups.size(),
                rows, unassignedFlat);
    }

    private void assignBatch(List<List<FlightPlanningDtos.GanttFlightItem>> groups,
                             List<FltCapacityAircraft> activeFleet,
                             Map<String, List<FlightPlanningDtos.GanttFlightItem>> assignedByAc,
                             Map<String, List<FltAircraftMaintenance>> maintByAc,
                             List<FltAirportWorkConfig> curfews,
                             List<List<FlightPlanningDtos.GanttFlightItem>> unassignedSink) {
        for (List<FlightPlanningDtos.GanttFlightItem> group : groups) {
            String firstDep = group.get(0).getDepAirportCode();
            // 优先匹配当前落地站恰好位于 firstDep 的飞机，其次按机队优先级尝试插缝
            List<FltCapacityAircraft> ordered = new ArrayList<>(activeFleet);
            ordered.sort(Comparator.comparingInt((FltCapacityAircraft ac) -> {
                List<FlightPlanningDtos.GanttFlightItem> ex = assignedByAc.get(ac.getAcNo());
                String curAp = ex.isEmpty() ? ac.getDefaultAirport() : ex.get(ex.size() - 1).getArrAirportCode();
                return Objects.equals(curAp, firstDep) ? 0 : 1;
            }).thenComparing(FltCapacityAircraft::getPlanPriority, Comparator.nullsLast(Integer::compareTo)));

            boolean placed = false;
            for (FltCapacityAircraft ac : ordered) {
                AircraftSlotConstraintChecker.CheckResult check = constraintChecker.checkGroupPlacement(
                        ac, false, group, assignedByAc.get(ac.getAcNo()),
                        maintByAc.getOrDefault(ac.getAcNo(), List.of()), curfews);
                if (check.valid()) {
                    assignToAircraft(ac.getAcNo(), group, assignedByAc.get(ac.getAcNo()), false);
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                unassignedSink.add(group);
            }
        }
    }

    /** 5 分钟步进滑窗尝试插缝（最多顺延 6 小时 = 72 步） */
    private boolean trySlideAndPlace(List<FlightPlanningDtos.GanttFlightItem> group,
                                     List<FltCapacityAircraft> activeFleet,
                                     Map<String, List<FlightPlanningDtos.GanttFlightItem>> assignedByAc,
                                     Map<String, List<FltAircraftMaintenance>> maintByAc,
                                     List<FltAirportWorkConfig> curfews) {
        for (int step = 1; step <= 72; step++) {
            long shiftMinutes = step * 5L;
            List<FlightPlanningDtos.GanttFlightItem> shifted = shiftGroup(group, shiftMinutes);
            for (FltCapacityAircraft ac : activeFleet) {
                if (constraintChecker.checkGroupPlacement(ac, false, shifted,
                        assignedByAc.get(ac.getAcNo()),
                        maintByAc.getOrDefault(ac.getAcNo(), List.of()), curfews).valid()) {
                    assignToAircraft(ac.getAcNo(), shifted, assignedByAc.get(ac.getAcNo()), true);
                    return true;
                }
            }
        }
        return false;
    }

    /** 依据年度收益预测版本（1@0@2@... 逐日班次串）过滤与配额扣减 */
    private List<List<FlightPlanningDtos.GanttFlightItem>> filterByYearTarget(
            List<List<FlightPlanningDtos.GanttFlightItem>> groups, FltCapacityIncomeVersion incomeVersion) {
        try {
            List<Map<String, Object>> routes = MAPPER.readValue(
                    incomeVersion.getRoutesForecastJson(), new TypeReference<>() {
                    });
            Map<String, Integer> quotaByFlight = new HashMap<>();
            for (Map<String, Object> r : routes) {
                String fltNo = String.valueOf(r.getOrDefault("flightNo", ""));
                int weeklyTarget = r.get("weeklyTarget") instanceof Number n ? n.intValue() : 7;
                quotaByFlight.put(fltNo, weeklyTarget);
            }
            List<List<FlightPlanningDtos.GanttFlightItem>> filtered = new ArrayList<>();
            Map<String, Integer> used = new HashMap<>();
            for (List<FlightPlanningDtos.GanttFlightItem> g : groups) {
                String key = g.get(0).getCarrierCode() + g.get(0).getFlightNo();
                Integer limit = quotaByFlight.get(key);
                if (limit == null) {
                    continue;
                }
                int count = used.getOrDefault(key, 0);
                if (count < limit) {
                    used.put(key, count + 1);
                    filtered.add(g);
                }
            }
            return filtered;
        } catch (Exception ex) {
            log.warn("年度收益运力预测解析失败，回退全量排班", ex);
            return groups;
        }
    }

    private void assignToAircraft(String acNo, List<FlightPlanningDtos.GanttFlightItem> group,
                                  List<FlightPlanningDtos.GanttFlightItem> sink, boolean predict) {
        for (FlightPlanningDtos.GanttFlightItem item : group) {
            item.setAcNo(acNo);
            item.setPredict(predict);
            sink.add(item);
        }
    }

    private List<FlightPlanningDtos.GanttFlightItem> shiftGroup(List<FlightPlanningDtos.GanttFlightItem> src, long minutes) {
        List<FlightPlanningDtos.GanttFlightItem> out = new ArrayList<>(src.size());
        for (FlightPlanningDtos.GanttFlightItem s : src) {
            FlightPlanningDtos.GanttFlightItem c = new FlightPlanningDtos.GanttFlightItem();
            c.setAcType(s.getAcType());
            c.setCarrierCode(s.getCarrierCode());
            c.setFlightNo(s.getFlightNo());
            c.setFlightDate(s.getFlightDate());
            c.setFlightSegDate(s.getFlightSegDate());
            c.setDepAirportCode(s.getDepAirportCode());
            c.setArrAirportCode(s.getArrAirportCode());
            c.setDri(s.getDri());
            c.setDepTimeBj(s.getDepTimeBj().plusMinutes(minutes));
            c.setArrTimeBj(s.getArrTimeBj().plusMinutes(minutes));
            c.setDepTimeUtc(s.getDepTimeUtc() != null ? s.getDepTimeUtc().plusMinutes(minutes) : null);
            c.setArrTimeUtc(s.getArrTimeUtc() != null ? s.getArrTimeUtc().plusMinutes(minutes) : null);
            c.setDepTimeLc(s.getDepTimeLc() != null ? s.getDepTimeLc().plusMinutes(minutes) : null);
            c.setArrTimeLc(s.getArrTimeLc() != null ? s.getArrTimeLc().plusMinutes(minutes) : null);
            c.setSerialNo(s.getSerialNo());
            c.setFlightLoopInfo(s.getFlightLoopInfo());
            c.setFltRoute(s.getFltRoute());
            c.setRegionCode(s.getRegionCode());
            c.setPredict(true);
            out.add(c);
        }
        return out;
    }

    private FlightPlanningDtos.GanttFlightItem toGanttItem(FltSeasonPool p, boolean predict) {
        FlightPlanningDtos.GanttFlightItem item = new FlightPlanningDtos.GanttFlightItem();
        item.setAcType(p.getActype());
        item.setCarrierCode(p.getCarrierCode());
        item.setFlightNo(p.getFlightNo());
        item.setFlightDate(p.getFlightDate());
        item.setFlightSegDate(p.getFlightSegDate());
        item.setDepAirportCode(p.getDepAirportCode());
        item.setArrAirportCode(p.getArrAirportCode());
        item.setDri(p.getDri());
        item.setDepTimeBj(p.getDepTimeBj());
        item.setArrTimeBj(p.getArrTimeBj());
        item.setDepTimeUtc(p.getDepTimeUtc());
        item.setArrTimeUtc(p.getArrTimeUtc());
        item.setDepTimeLc(p.getDepTimeLc());
        item.setArrTimeLc(p.getArrTimeLc());
        item.setSerialNo(p.getSerialNo());
        item.setFlightLoopInfo(p.getPoolPlanGroupKey());
        item.setFltRoute(p.getFltRoute());
        item.setRegionCode(p.getRegionCode());
        item.setPredict(predict);
        return item;
    }
}
