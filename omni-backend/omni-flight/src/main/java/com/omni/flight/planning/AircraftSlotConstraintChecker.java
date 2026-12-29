package com.omni.flight.planning;

import com.omni.flight.dto.FlightPlanningDtos;
import com.omni.flight.entity.FltAircraftMaintenance;
import com.omni.flight.entity.FltAirportWorkConfig;
import com.omni.flight.entity.FltCapacityAircraft;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 网络运力甘特图排班强约束校验器。
 * <p>
 * 强制校验五大航空运行硬约束：
 * <ol>
 *   <li>环间最小过站时间 &gt;= 3 小时（{@code BETWEEN_LOOP_MIN_HOURS = 3}）且机场衔接连续；</li>
 *   <li>机型精确匹配（虚拟飞机豁免）；</li>
 *   <li>A/C 检定检维修黑窗不可重叠；</li>
 *   <li>机场本地时间宵禁窗口不可落入（支持常规 {@code start &lt; end} 与跨午夜 {@code start &gt; end}）；</li>
 *   <li>每日最大飞行小时上限（跨日按 24:00 拆分、分钟向上取整 {@code (min + 59) / 60}）。</li>
 * </ol>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Component
public class AircraftSlotConstraintChecker {

    /** 环间最小过站小时数 */
    public static final int BETWEEN_LOOP_MIN_HOURS = 3;

    /** 校验结果 */
    public record CheckResult(boolean valid, String reason) {
        public static CheckResult ok() {
            return new CheckResult(true, null);
        }

        public static CheckResult fail(String reason) {
            return new CheckResult(false, reason);
        }
    }

    /**
     * 校验一组连飞航班环是否可排入指定飞机。
     */
    public CheckResult checkGroupPlacement(FltCapacityAircraft aircraft,
                                           boolean virtualAircraft,
                                           List<FlightPlanningDtos.GanttFlightItem> groupLegs,
                                           List<FlightPlanningDtos.GanttFlightItem> existingFlights,
                                           List<FltAircraftMaintenance> maintenances,
                                           List<FltAirportWorkConfig> curfews) {
        if (groupLegs == null || groupLegs.isEmpty()) {
            return CheckResult.fail("航班环为空");
        }
        List<FlightPlanningDtos.GanttFlightItem> sortedGroup = groupLegs.stream()
                .sorted(Comparator.comparing(FlightPlanningDtos.GanttFlightItem::getDepTimeBj))
                .toList();

        // 1. 机型匹配（虚拟飞机豁免）
        if (!virtualAircraft && aircraft != null) {
            for (FlightPlanningDtos.GanttFlightItem leg : sortedGroup) {
                if (!Objects.equals(aircraft.getAcType(), leg.getAcType())) {
                    return CheckResult.fail("机型不匹配: 飞机=" + aircraft.getAcType() + ", 航班=" + leg.getAcType());
                }
            }
        }

        // 2. 机场本地时间宵禁校验
        for (FlightPlanningDtos.GanttFlightItem leg : sortedGroup) {
            LocalDateTime depLc = leg.getDepTimeLc() != null ? leg.getDepTimeLc() : leg.getDepTimeBj();
            LocalDateTime arrLc = leg.getArrTimeLc() != null ? leg.getArrTimeLc() : leg.getArrTimeBj();
            if (isInCurfew(leg.getDepAirportCode(), depLc, curfews)) {
                return CheckResult.fail("起飞落入机场宵禁窗口: " + leg.getDepAirportCode() + " " + depLc);
            }
            if (isInCurfew(leg.getArrAirportCode(), arrLc, curfews)) {
                return CheckResult.fail("落地落入机场宵禁窗口: " + leg.getArrAirportCode() + " " + arrLc);
            }
        }

        LocalDateTime groupStart = sortedGroup.get(0).getDepTimeBj();
        LocalDateTime groupEnd = sortedGroup.get(sortedGroup.size() - 1).getArrTimeBj();

        // 3. A/C 检定检维修黑窗冲突校验
        if (maintenances != null && !virtualAircraft) {
            for (FltAircraftMaintenance m : maintenances) {
                if (!groupEnd.isBefore(m.getStartTime()) && !groupStart.isAfter(m.getEndTime())) {
                    return CheckResult.fail("与飞机 " + m.getAcNo() + " " + m.getMaintenanceType()
                            + "检维修窗口冲突[" + m.getStartTime() + "~" + m.getEndTime() + "]");
                }
            }
        }

        // 4. 与该机既有航班的时间冲突、3h 环间缓冲与航站连续性校验
        if (existingFlights != null && !existingFlights.isEmpty()) {
            List<FlightPlanningDtos.GanttFlightItem> sortedExisting = existingFlights.stream()
                    .sorted(Comparator.comparing(FlightPlanningDtos.GanttFlightItem::getDepTimeBj))
                    .toList();
            String groupFirstDep = sortedGroup.get(0).getDepAirportCode();
            String groupLastArr = sortedGroup.get(sortedGroup.size() - 1).getArrAirportCode();
            for (FlightPlanningDtos.GanttFlightItem ex : sortedExisting) {
                if (!groupEnd.isBefore(ex.getDepTimeBj()) && !groupStart.isAfter(ex.getArrTimeBj())) {
                    return CheckResult.fail("与同机既有航班 " + ex.getCarrierCode() + ex.getFlightNo() + " 时间重叠");
                }
            }
            // 找到紧邻前序与后序航班
            FlightPlanningDtos.GanttFlightItem prev = null;
            FlightPlanningDtos.GanttFlightItem next = null;
            for (FlightPlanningDtos.GanttFlightItem ex : sortedExisting) {
                if (!ex.getArrTimeBj().isAfter(groupStart)) {
                    prev = ex;
                } else if (next == null && !ex.getDepTimeBj().isBefore(groupEnd)) {
                    next = ex;
                }
            }
            if (prev != null) {
                if (Duration.between(prev.getArrTimeBj(), groupStart).toMinutes() < BETWEEN_LOOP_MIN_HOURS * 60L) {
                    return CheckResult.fail("距前序航班过站不足 " + BETWEEN_LOOP_MIN_HOURS + " 小时");
                }
                if (!Objects.equals(prev.getArrAirportCode(), groupFirstDep)) {
                    return CheckResult.fail("与前序落地站不衔接: " + prev.getArrAirportCode() + " != " + groupFirstDep);
                }
            }
            if (next != null) {
                if (Duration.between(groupEnd, next.getDepTimeBj()).toMinutes() < BETWEEN_LOOP_MIN_HOURS * 60L) {
                    return CheckResult.fail("距后序航班过站不足 " + BETWEEN_LOOP_MIN_HOURS + " 小时");
                }
                if (!Objects.equals(groupLastArr, next.getDepAirportCode())) {
                    return CheckResult.fail("与后序起飞站不衔接: " + groupLastArr + " != " + next.getDepAirportCode());
                }
            }
        }

        // 5. 每日最大飞行小时上限校验（跨日 24:00 拆分、向上取整）
        int maxDayHours = (virtualAircraft || aircraft == null || aircraft.getMaxDayHours() == null)
                ? 24 : aircraft.getMaxDayHours();
        Map<LocalDate, Long> dayMinutes = new HashMap<>();
        if (existingFlights != null) {
            for (FlightPlanningDtos.GanttFlightItem f : existingFlights) {
                accumulateDailyMinutes(dayMinutes, f.getDepTimeBj(), f.getArrTimeBj());
            }
        }
        for (FlightPlanningDtos.GanttFlightItem leg : sortedGroup) {
            accumulateDailyMinutes(dayMinutes, leg.getDepTimeBj(), leg.getArrTimeBj());
        }
        for (Map.Entry<LocalDate, Long> entry : dayMinutes.entrySet()) {
            long ceilHours = (entry.getValue() + 59) / 60;
            if (ceilHours > maxDayHours) {
                return CheckResult.fail("超出飞机单日最大飞行小时上限(" + maxDayHours + "h): "
                        + entry.getKey() + " 达 " + ceilHours + "h");
            }
        }
        return CheckResult.ok();
    }

    /**
     * 判断指定机场当地时间是否落入生效的宵禁/维护禁飞窗口（支持跨午夜 start > end）。
     */
    public boolean isInCurfew(String airportCode, LocalDateTime localTime, List<FltAirportWorkConfig> curfews) {
        if (curfews == null || curfews.isEmpty() || localTime == null) {
            return false;
        }
        LocalDate d = localTime.toLocalDate();
        LocalTime t = localTime.toLocalTime();
        for (FltAirportWorkConfig cfg : curfews) {
            if (!Integer.valueOf(1).equals(cfg.getValid()) || !airportCode.equalsIgnoreCase(cfg.getAirportCode())) {
                continue;
            }
            if (cfg.getConfigStartDate() != null && d.isBefore(cfg.getConfigStartDate())) {
                continue;
            }
            if (cfg.getConfigEndDate() != null && d.isAfter(cfg.getConfigEndDate())) {
                continue;
            }
            LocalTime start = cfg.getWorkStartTime();
            LocalTime end = cfg.getWorkEndTime();
            if (start == null || end == null) {
                continue;
            }
            if (start.isBefore(end)) {
                if (!t.isBefore(start) && !t.isAfter(end)) {
                    return true;
                }
            } else {
                // 跨午夜宵禁（如 23:00 ~ 05:00）：>=23:00 或 <=05:00 均命中
                if (!t.isBefore(start) || !t.isAfter(end)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 跨日按 24:00 切分累计每日飞行分钟数 */
    public void accumulateDailyMinutes(Map<LocalDate, Long> dayMinutes, LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start)) {
            return;
        }
        LocalDateTime cursor = start;
        while (cursor.isBefore(end)) {
            LocalDateTime nextMidnight = cursor.toLocalDate().plusDays(1).atStartOfDay();
            LocalDateTime segEnd = end.isBefore(nextMidnight) ? end : nextMidnight;
            long mins = Duration.between(cursor, segEnd).toMinutes();
            dayMinutes.merge(cursor.toLocalDate(), mins, Long::sum);
            cursor = segEnd;
        }
    }
}
