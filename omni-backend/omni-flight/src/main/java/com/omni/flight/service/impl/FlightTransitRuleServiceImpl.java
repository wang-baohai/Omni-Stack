package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltTransitConnectRule;
import com.omni.flight.mapper.FltTransitConnectRuleMapper;
import com.omni.flight.service.FlightTimeZoneService;
import com.omni.flight.service.FlightTransitRuleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;

/**
 * 中转衔接规则服务实现（支持 UTC 精准时长、货物类型、进港时间窗与绝对/相对衔接模式）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightTransitRuleServiceImpl implements FlightTransitRuleService {

    private static final int DEFAULT_DD_MINUTES = 120;
    private static final int DEFAULT_II_MINUTES = 150;
    private static final int DEFAULT_DI_MINUTES = 180;
    private static final LocalTime DAY_START = LocalTime.of(0, 0, 0);
    private static final LocalTime DAY_END = LocalTime.of(23, 59, 0);

    private final FltTransitConnectRuleMapper transitRuleMapper;
    private final FlightTimeZoneService timeZoneService;

    /** {@inheritDoc} */
    @Override
    public List<FltTransitConnectRule> listRules(String airportCode) {
        LambdaQueryWrapper<FltTransitConnectRule> wrapper = new LambdaQueryWrapper<FltTransitConnectRule>()
                .orderByAsc(FltTransitConnectRule::getAirportCode, FltTransitConnectRule::getInDi,
                        FltTransitConnectRule::getOutDi, FltTransitConnectRule::getCargoType);
        if (StringUtils.hasText(airportCode)) {
            wrapper.eq(FltTransitConnectRule::getAirportCode, airportCode.trim().toUpperCase(Locale.ROOT));
        }
        return transitRuleMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltTransitConnectRule saveRule(Long id, FlightDtos.TransitRuleSaveRequest request) {
        String airport = request.getAirportCode().trim().toUpperCase(Locale.ROOT);
        String inDi = request.getInDi().trim().toUpperCase(Locale.ROOT);
        String outDi = request.getOutDi().trim().toUpperCase(Locale.ROOT);
        String cargoType = StringUtils.hasText(request.getCargoType())
                ? request.getCargoType().trim().toUpperCase(Locale.ROOT) : "***";
        String connectType = StringUtils.hasText(request.getConnectType()) ? request.getConnectType().trim() : "1";
        LocalTime newFrom = request.getInTimeFrom() != null ? request.getInTimeFrom() : DAY_START;
        LocalTime newTo = request.getInTimeTo() != null ? request.getInTimeTo() : DAY_END;
        if (newTo.isBefore(newFrom)) {
            throw new BusinessException(400, "进港截止时刻不能早于起始时刻");
        }
        if ("0".equals(connectType) && request.getConnectTime() == null) {
            throw new BusinessException(400, "绝对时刻衔接模式（connectType=0）必须指定出港衔接时刻");
        }

        // 同维度下校验进港时间窗不得重叠
        List<FltTransitConnectRule> siblings = transitRuleMapper.selectList(
                new LambdaQueryWrapper<FltTransitConnectRule>()
                        .eq(FltTransitConnectRule::getAirportCode, airport)
                        .eq(FltTransitConnectRule::getInDi, inDi)
                        .eq(FltTransitConnectRule::getOutDi, outDi)
                        .eq(FltTransitConnectRule::getCargoType, cargoType)
                        .ne(id != null, FltTransitConnectRule::getId, id));
        for (FltTransitConnectRule sibling : siblings) {
            LocalTime oldFrom = sibling.getInTimeFrom() != null ? sibling.getInTimeFrom() : DAY_START;
            LocalTime oldTo = sibling.getInTimeTo() != null ? sibling.getInTimeTo() : DAY_END;
            if (!newTo.isBefore(oldFrom) && !newFrom.isAfter(oldTo)) {
                throw new BusinessException(409,
                        "同维度中转衔接规则进港时段重叠: " + airport + " " + inDi + "->" + outDi + " (" + cargoType + ")");
            }
        }

        FltTransitConnectRule entity;
        if (id != null) {
            entity = transitRuleMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "中转衔接规则不存在");
            }
        } else {
            entity = new FltTransitConnectRule();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setAirportCode(airport);
        entity.setInDi(inDi);
        entity.setOutDi(outDi);
        entity.setCargoType(cargoType);
        entity.setInTimeFrom(request.getInTimeFrom());
        entity.setInTimeTo(request.getInTimeTo());
        entity.setConnectType(connectType);
        entity.setConnectTime(request.getConnectTime());
        entity.setDayInterval(request.getDayInterval() != null ? request.getDayInterval() : 0);
        entity.setMinConnectMinutes(request.getMinConnectMinutes() != null ? request.getMinConnectMinutes() : 120);
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim() : "NORMAL");
        if (id != null) {
            transitRuleMapper.updateById(entity);
        } else {
            transitRuleMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRule(Long id) {
        FltTransitConnectRule entity = transitRuleMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "中转衔接规则不存在");
        }
        transitRuleMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.TransitValidateResult validateTransitConnections(List<FlightDtos.TransitLegItem> legs) {
        if (legs == null || legs.size() <= 1) {
            return new FlightDtos.TransitValidateResult(true, null, null, null, "直飞航段无需中转衔接校验");
        }
        for (int i = 0; i < legs.size() - 1; i++) {
            FlightDtos.TransitLegItem prev = legs.get(i);
            FlightDtos.TransitLegItem next = legs.get(i + 1);
            String transitAirport = prev.getArrAirportCode().trim().toUpperCase(Locale.ROOT);
            String nextDep = next.getDepAirportCode().trim().toUpperCase(Locale.ROOT);
            if (!transitAirport.equals(nextDep)) {
                return new FlightDtos.TransitValidateResult(
                        false, transitAirport, null, null,
                        "相邻航段起降站未衔接: " + transitAirport + " != " + nextDep);
            }
            long actualMinutes = calculateConnectMinutes(transitAirport, prev.getPlanArrTimeLc(), next.getPlanDepTimeLc());
            String inDi = prev.getDi().trim().toUpperCase(Locale.ROOT);
            String outDi = next.getDi().trim().toUpperCase(Locale.ROOT);
            String cargoType = StringUtils.hasText(prev.getCargoType())
                    ? prev.getCargoType().trim().toUpperCase(Locale.ROOT)
                    : (StringUtils.hasText(next.getCargoType()) ? next.getCargoType().trim().toUpperCase(Locale.ROOT) : "***");

            List<FltTransitConnectRule> matchedRules = matchRules(transitAirport, inDi, outDi, cargoType,
                    prev.getPlanArrTimeLc().toLocalTime());
            if (matchedRules.isEmpty()) {
                int requiredMinutes = resolveDefaultMinutes(inDi, outDi);
                if (actualMinutes < requiredMinutes) {
                    return new FlightDtos.TransitValidateResult(
                            false, transitAirport, actualMinutes, requiredMinutes,
                            String.format("中转站 %s（%s->%s）衔接时间不足：实际 %d 分钟，最小要求 %d 分钟",
                                    transitAirport, inDi, outDi, actualMinutes, requiredMinutes));
                }
                continue;
            }
            // 命中任意规则不满足即拒绝（支持 connectType=0 绝对时刻+跨天 与 connectType=1 相对分钟数）
            for (FltTransitConnectRule rule : matchedRules) {
                if ("0".equals(rule.getConnectType()) && rule.getConnectTime() != null) {
                    int days = rule.getDayInterval() != null ? rule.getDayInterval() : 0;
                    LocalDateTime earliestOutLc = prev.getPlanArrTimeLc().toLocalDate()
                            .plusDays(days).atTime(rule.getConnectTime());
                    if (next.getPlanDepTimeLc().isBefore(earliestOutLc)) {
                        int reqMin = (int) Math.max(0L, Duration.between(prev.getPlanArrTimeLc(), earliestOutLc).toMinutes());
                        return new FlightDtos.TransitValidateResult(
                                false, transitAirport, actualMinutes, reqMin,
                                String.format("中转站 %s（%s->%s）未满足绝对衔接时刻要求：最早可衔接 %s，实际出港 %s",
                                        transitAirport, inDi, outDi, earliestOutLc, next.getPlanDepTimeLc()));
                    }
                } else {
                    int requiredMinutes = rule.getMinConnectMinutes() != null
                            ? rule.getMinConnectMinutes() : resolveDefaultMinutes(inDi, outDi);
                    if (actualMinutes < requiredMinutes) {
                        return new FlightDtos.TransitValidateResult(
                                false, transitAirport, actualMinutes, requiredMinutes,
                                String.format("中转站 %s（%s->%s）衔接时间不足：实际 %d 分钟，最小要求 %d 分钟",
                                        transitAirport, inDi, outDi, actualMinutes, requiredMinutes));
                    }
                }
            }
        }
        return new FlightDtos.TransitValidateResult(true, null, null, null, "中转衔接时间校验通过");
    }

    private long calculateConnectMinutes(String transitAirport, LocalDateTime arrLc, LocalDateTime depLc) {
        if (timeZoneService != null) {
            Instant arrInstant = timeZoneService.lcToInstant(transitAirport, arrLc);
            Instant depInstant = timeZoneService.lcToInstant(transitAirport, depLc);
            if (arrInstant != null && depInstant != null) {
                return Duration.between(arrInstant, depInstant).toMinutes();
            }
        }
        return Duration.between(arrLc, depLc).toMinutes();
    }

    private List<FltTransitConnectRule> matchRules(String airportCode, String inDi, String outDi,
                                                   String cargoType, LocalTime inTime) {
        List<FltTransitConnectRule> candidates = transitRuleMapper.selectList(
                new LambdaQueryWrapper<FltTransitConnectRule>()
                        .eq(FltTransitConnectRule::getAirportCode, airportCode)
                        .in(FltTransitConnectRule::getInDi, List.of(inDi, "A"))
                        .in(FltTransitConnectRule::getOutDi, List.of(outDi, "A"))
                        .eq(FltTransitConnectRule::getStatus, "NORMAL"));
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        return candidates.stream()
                .filter(r -> {
                    String ct = StringUtils.hasText(r.getCargoType()) ? r.getCargoType().trim().toUpperCase(Locale.ROOT) : "***";
                    return "***".equals(ct) || ct.equals(cargoType);
                })
                .filter(r -> {
                    if (r.getInTimeFrom() == null && r.getInTimeTo() == null) {
                        return true;
                    }
                    LocalTime from = r.getInTimeFrom() != null ? r.getInTimeFrom() : DAY_START;
                    LocalTime to = r.getInTimeTo() != null ? r.getInTimeTo() : DAY_END;
                    return !inTime.isBefore(from) && inTime.isBefore(to);
                })
                .toList();
    }

    private int resolveDefaultMinutes(String inDi, String outDi) {
        if ("D".equals(inDi) && "D".equals(outDi)) {
            return DEFAULT_DD_MINUTES;
        }
        if ("I".equals(inDi) && "I".equals(outDi)) {
            return DEFAULT_II_MINUTES;
        }
        return DEFAULT_DI_MINUTES;
    }
}
