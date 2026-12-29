package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltSeasonAirportScr;
import com.omni.flight.entity.FltSeasonAirportScrVersion;
import com.omni.flight.entity.FltSeasonApply;
import com.omni.flight.entity.FltSeasonFlightTime;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltSeasonAirportScrMapper;
import com.omni.flight.mapper.FltSeasonAirportScrVersionMapper;
import com.omni.flight.mapper.FltSeasonApplyMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeMapper;
import com.omni.flight.service.FlightExecutionRateService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 航季三口径 80% 时刻执行率核算服务实现。
 * <p>
 * 规则：同一航季、同一航班号下，每个自然日在分母（计划日期集合）与分子（非取消实际执行日期集合）中各至多计 1 次；
 * 合规分级：0% 为 {@code NOT_EXECUTED}、&lt;80% 为 {@code NEEDS_IMPROVEMENT}、&gt;=80% 为 {@code NORMAL}（满足 IATA HDB 保留门槛）。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightExecutionRateServiceImpl implements FlightExecutionRateService {

    private static final BigDecimal THRESHOLD_80 = new BigDecimal("80.00");

    private final FltSeasonFlightTimeMapper domesticTimeMapper;
    private final FltSeasonAirportScrMapper airportScrMapper;
    private final FltSeasonAirportScrVersionMapper scrVersionMapper;
    private final FltSeasonApplyMapper seasonApplyMapper;
    private final FltDynamicLegMapper dynamicLegMapper;

    /** {@inheritDoc} */
    @Override
    public FlightSeasonScrDtos.ExecutionRateResultVO queryExecutionRate(
            FlightSeasonScrDtos.ExecutionRateQueryRequest request) {
        String session = request.getFlightSession().trim().toUpperCase(Locale.ROOT);
        String carrierFlight = request.getFlightCarrierNo().trim().toUpperCase(Locale.ROOT);
        if (carrierFlight.length() < 3) {
            throw new BusinessException(400, "航班号格式错误（需包含2位承运人+航班号，如 CK221）");
        }
        String carrier = carrierFlight.substring(0, 2);
        String flightNo = carrierFlight.substring(2);
        String rateType = request.getRateType().trim().toUpperCase(Locale.ROOT);

        Set<LocalDate> plannedDates = resolvePlannedDates(session, carrierFlight, rateType,
                request.getStartDate(), request.getEndDate());
        Set<LocalDate> executedDates = resolveExecutedDates(carrier, flightNo, plannedDates);

        Map<Integer, Integer> plannedByDow = new HashMap<>();
        Map<Integer, Integer> executedByDow = new HashMap<>();
        for (LocalDate d : plannedDates) {
            int dow = d.getDayOfWeek().getValue();
            plannedByDow.merge(dow, 1, Integer::sum);
            if (executedDates.contains(d)) {
                executedByDow.merge(dow, 1, Integer::sum);
            }
        }

        List<FlightSeasonScrDtos.WeekdayExecutionRateVO> weekdayDetails = new ArrayList<>();
        for (int dow = 1; dow <= 7; dow++) {
            int p = plannedByDow.getOrDefault(dow, 0);
            int e = executedByDow.getOrDefault(dow, 0);
            BigDecimal r = calcRate(e, p);
            weekdayDetails.add(new FlightSeasonScrDtos.WeekdayExecutionRateVO(
                    dow, p, e, r.toPlainString(), classify(r, p)));
        }

        int totalPlanned = plannedDates.size();
        int totalExecuted = executedDates.size();
        BigDecimal overall = calcRate(totalExecuted, totalPlanned);
        Map<String, Object> meta = Map.of("iataThresholdPct", "80.00", "carrierCode", carrier, "flightNo", flightNo);
        return new FlightSeasonScrDtos.ExecutionRateResultVO(
                session, carrierFlight, rateType, totalPlanned, totalExecuted,
                overall.toPlainString(), classify(overall, totalPlanned), weekdayDetails, meta);
    }

    private Set<LocalDate> resolvePlannedDates(String session, String carrierFlight, String rateType,
                                               LocalDate filterStart, LocalDate filterEnd) {
        Set<LocalDate> dates = new HashSet<>();
        switch (rateType) {
            case "DOMESTIC" -> {
                List<FltSeasonFlightTime> rows = domesticTimeMapper.selectList(
                        new LambdaQueryWrapper<FltSeasonFlightTime>()
                                .eq(FltSeasonFlightTime::getFlightSession, session)
                                .eq(FltSeasonFlightTime::getFlightCarrierNo, carrierFlight));
                for (FltSeasonFlightTime row : rows) {
                    collectDates(dates, row.getStartDate(), row.getEndDate(), row.getFltWeek(), filterStart, filterEnd);
                }
            }
            case "INTERNATIONAL" -> {
                FltSeasonAirportScrVersion latestSal = scrVersionMapper.selectOne(
                        new LambdaQueryWrapper<FltSeasonAirportScrVersion>()
                                .eq(FltSeasonAirportScrVersion::getFlightSession, session)
                                .eq(FltSeasonAirportScrVersion::getScrType, "SAL")
                                .orderByDesc(FltSeasonAirportScrVersion::getId)
                                .last("LIMIT 1"));
                LambdaQueryWrapper<FltSeasonAirportScr> q = new LambdaQueryWrapper<FltSeasonAirportScr>()
                        .eq(FltSeasonAirportScr::getFlightSession, session)
                        .eq(FltSeasonAirportScr::getScrType, "SAL")
                        .and(w -> w.eq(FltSeasonAirportScr::getFirstFltNo, carrierFlight)
                                .or().eq(FltSeasonAirportScr::getSecondFltNo, carrierFlight));
                if (latestSal != null) {
                    q.eq(FltSeasonAirportScr::getIsVersion, "Y")
                            .eq(FltSeasonAirportScr::getVersionId, latestSal.getId());
                } else {
                    q.eq(FltSeasonAirportScr::getIsVersion, "N");
                }
                for (FltSeasonAirportScr row : airportScrMapper.selectList(q)) {
                    String week = row.getFltWeekBj() != null ? row.getFltWeekBj() : row.getFltWeekUtc();
                    collectDates(dates, row.getStartDate(), row.getEndDate(), week, filterStart, filterEnd);
                }
            }
            case "TRAFFIC_RIGHT" -> {
                List<FltSeasonApply> applies = seasonApplyMapper.selectList(
                        new LambdaQueryWrapper<FltSeasonApply>()
                                .eq(FltSeasonApply::getFlightSession, session)
                                .and(w -> w.eq(FltSeasonApply::getDepFlightNo, carrierFlight)
                                        .or().eq(FltSeasonApply::getArrFlightNo, carrierFlight)));
                for (FltSeasonApply apply : applies) {
                    if (carrierFlight.equalsIgnoreCase(apply.getDepFlightNo())) {
                        collectDates(dates, apply.getApplyStartDate(), apply.getApplyEndDate(),
                                apply.getDepFlightWeek(), filterStart, filterEnd);
                    }
                    if (carrierFlight.equalsIgnoreCase(apply.getArrFlightNo())) {
                        collectDates(dates, apply.getApplyStartDate(), apply.getApplyEndDate(),
                                apply.getArrFlightWeek(), filterStart, filterEnd);
                    }
                }
            }
            default -> throw new BusinessException(400, "不支持的执行率口径: " + rateType);
        }
        return dates;
    }

    private Set<LocalDate> resolveExecutedDates(String carrier, String flightNo, Set<LocalDate> plannedDates) {
        if (plannedDates.isEmpty()) {
            return Set.of();
        }
        LocalDate minDate = plannedDates.stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate maxDate = plannedDates.stream().max(LocalDate::compareTo).orElseThrow();
        List<FltDynamicLeg> executed = dynamicLegMapper.selectList(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getCarrierCode, carrier)
                .eq(FltDynamicLeg::getFlightNo, flightNo)
                .eq(FltDynamicLeg::getLegType, "PHYSICAL")
                .ne(FltDynamicLeg::getFlightStatus, "CANCEL")
                .ge(FltDynamicLeg::getFlightDate, minDate)
                .le(FltDynamicLeg::getFlightDate, maxDate));
        Set<LocalDate> result = new HashSet<>();
        for (FltDynamicLeg leg : executed) {
            if (plannedDates.contains(leg.getFlightDate())) {
                result.add(leg.getFlightDate());
            }
        }
        return result;
    }

    private void collectDates(Set<LocalDate> sink, LocalDate start, LocalDate end, String weekStr,
                              LocalDate filterStart, LocalDate filterEnd) {
        if (start == null || end == null || weekStr == null || weekStr.isEmpty()) {
            return;
        }
        LocalDate s = (filterStart != null && filterStart.isAfter(start)) ? filterStart : start;
        LocalDate e = (filterEnd != null && filterEnd.isBefore(end)) ? filterEnd : end;
        for (LocalDate d = s; !d.isAfter(e); d = d.plusDays(1)) {
            if (weekStr.indexOf((char) ('0' + d.getDayOfWeek().getValue())) >= 0) {
                sink.add(d);
            }
        }
    }

    private BigDecimal calcRate(int executed, int planned) {
        if (planned <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(executed)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(planned), 2, RoundingMode.HALF_UP);
    }

    private String classify(BigDecimal rate, int planned) {
        if (planned <= 0 || rate.compareTo(BigDecimal.ZERO) == 0) {
            return "NOT_EXECUTED";
        }
        return rate.compareTo(THRESHOLD_80) >= 0 ? "NORMAL" : "NEEDS_IMPROVEMENT";
    }
}
