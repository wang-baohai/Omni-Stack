package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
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
import com.omni.flight.entity.FltSeasonPoolStatis;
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
import com.omni.flight.service.FlightPoolPlanService;
import com.omni.flight.service.FlightTimeZoneService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 航季闭环航线与运力池计划服务实现（含航权与国内/国际 SAL 逐站时刻校验、告警标记与每日展开）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightPoolPlanServiceImpl implements FlightPoolPlanService {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    private final FltLoopRouteMapper loopRouteMapper;
    private final FltSeasonPoolPlanMapper poolPlanMapper;
    private final FltSeasonPoolMapper poolMapper;
    private final FltSeasonPoolStatisMapper poolStatisMapper;
    private final FltSeasonApplyMapper seasonApplyMapper;
    private final FltSeasonFlightTimeMapper domesticTimeMapper;
    private final FltSeasonFlightTimeDetailMapper domesticDetailMapper;
    private final FltSeasonAirportScrMapper airportScrMapper;
    private final FltSeasonAirportScrVersionMapper scrVersionMapper;
    private final FltAirportMapper airportMapper;
    private final FlightTimeZoneService timeZoneService;

    /** {@inheritDoc} */
    @Override
    public List<FltLoopRoute> listLoopRoutes(String flightSession) {
        LambdaQueryWrapper<FltLoopRoute> w = new LambdaQueryWrapper<FltLoopRoute>()
                .orderByAsc(FltLoopRoute::getRegionCode, FltLoopRoute::getLoopCode);
        if (StringUtils.hasText(flightSession)) {
            w.eq(FltLoopRoute::getFlightSession, upper(flightSession));
        }
        return loopRouteMapper.selectList(w);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltLoopRoute saveLoopRoute(Long id, FlightPlanningDtos.LoopRouteSaveRequest request) {
        validateClosedLoop(request.getLegs());
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltLoopRoute entity;
        if (id != null) {
            entity = loopRouteMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "闭环航线配置不存在");
            }
        } else {
            entity = new FltLoopRoute();
            entity.setTenantId(tenantId);
        }
        entity.setFlightSession(upper(request.getFlightSession()));
        entity.setLoopCode(upper(request.getLoopCode()));
        entity.setRegionCode(upper(request.getRegionCode()));
        entity.setFirstFlightNo(upper(request.getLegs().get(0).getFlightNo()));
        entity.setStartDate(request.getStartDate());
        entity.setEndDate(request.getEndDate());
        entity.setLegsJson(toJson(request.getLegs()));
        if (id != null) {
            loopRouteMapper.updateById(entity);
        } else {
            loopRouteMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteLoopRoute(Long id) {
        if (loopRouteMapper.selectById(id) == null) {
            throw new BusinessException(404, "闭环航线配置不存在");
        }
        loopRouteMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int copyLoopRoutesToSession(String fromSession, String toSession) {
        List<FltLoopRoute> sources = listLoopRoutes(fromSession);
        int count = 0;
        for (FltLoopRoute src : sources) {
            FltLoopRoute copy = new FltLoopRoute();
            BeanUtils.copyProperties(src, copy);
            copy.setId(null);
            copy.setFlightSession(upper(toSession));
            loopRouteMapper.insert(copy);
            count++;
        }
        return count;
    }

    /** {@inheritDoc} */
    @Override
    public List<FltSeasonPoolPlan> listPoolPlans(String flightSession, String flightCarrierNo) {
        LambdaQueryWrapper<FltSeasonPoolPlan> w = new LambdaQueryWrapper<FltSeasonPoolPlan>()
                .orderByAsc(FltSeasonPoolPlan::getRegionCode, FltSeasonPoolPlan::getFlightCarrierNo,
                        FltSeasonPoolPlan::getStartDate);
        if (StringUtils.hasText(flightSession)) {
            w.eq(FltSeasonPoolPlan::getFlightSession, upper(flightSession));
        }
        if (StringUtils.hasText(flightCarrierNo)) {
            w.like(FltSeasonPoolPlan::getFlightCarrierNo, upper(flightCarrierNo));
        }
        return poolPlanMapper.selectList(w);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltSeasonPoolPlan savePoolPlan(Long id, FlightPlanningDtos.PoolPlanSaveRequest request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessException(400, "结束日期不能早于开始日期");
        }
        if (request.getStops().size() > 5) {
            throw new BusinessException(400, "航季运力池最多支持 5 个航段");
        }
        String session = upper(request.getFlightSession());
        String carrierFlight = upper(request.getFlightCarrierNo());
        StringBuilder routeBuilder = new StringBuilder(upper(request.getStops().get(0).getDepAirport()));
        for (int i = 0; i < request.getStops().size(); i++) {
            FlightPlanningDtos.PoolStopLegInput stop = request.getStops().get(i);
            String dep = upper(stop.getDepAirport());
            String arr = upper(stop.getArrAirport());
            if (dep.equals(arr)) {
                throw new BusinessException(400, "航段起降站不能相同: " + dep);
            }
            if (i > 0 && !upper(request.getStops().get(i - 1).getArrAirport()).equals(dep)) {
                throw new BusinessException(400, "运力池经停航站不连续");
            }
            routeBuilder.append('-').append(arr);
        }

        // 执行航权与逐站时刻合规校验（告警不阻断，落 IS_IMPORT_WARN=Y 与 WARN_REMARK）
        List<String> warnings = validateRightsAndStationTimes(session, carrierFlight, request.getStops());

        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltSeasonPoolPlan entity;
        if (id != null) {
            entity = poolPlanMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "运力池计划不存在");
            }
            entity.setUpdateVersion((entity.getUpdateVersion() != null ? entity.getUpdateVersion() : 1) + 1);
        } else {
            entity = new FltSeasonPoolPlan();
            entity.setTenantId(tenantId);
            entity.setUpdateVersion(1);
        }
        entity.setFlightSession(session);
        entity.setFlightCarrierNo(carrierFlight);
        entity.setActype(upper(request.getActype()));
        entity.setRegionCode(upper(request.getRegionCode()));
        entity.setFltWeekBj(request.getFltWeekBj().trim());
        entity.setFltWeekUtc(request.getFltWeekBj().trim());
        entity.setFltWeekLc(request.getFltWeekBj().trim());
        entity.setDri(StringUtils.hasText(request.getDri()) ? upper(request.getDri()) : "I");
        entity.setFltRoute(routeBuilder.toString());
        entity.setStartDate(request.getStartDate());
        entity.setEndDate(request.getEndDate());
        entity.setStopsJson(toJson(request.getStops()));
        entity.setIsConfirm("Y");
        entity.setIsImportWarn(warnings.isEmpty() ? "N" : "Y");
        entity.setWarnRemark(warnings.isEmpty() ? null : truncate(String.join("; ", warnings), 500));

        if (id != null) {
            poolPlanMapper.updateById(entity);
        } else {
            poolPlanMapper.insert(entity);
        }
        generatePoolForPlan(entity.getId());
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePoolPlan(Long id) {
        if (poolPlanMapper.selectById(id) == null) {
            throw new BusinessException(404, "运力池计划不存在");
        }
        poolMapper.delete(new LambdaQueryWrapper<FltSeasonPool>().eq(FltSeasonPool::getPlanId, id));
        poolStatisMapper.delete(new LambdaQueryWrapper<FltSeasonPoolStatis>().eq(FltSeasonPoolStatis::getPlanId, id));
        poolPlanMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<FltSeasonPoolPlan> splitPoolPlan(FlightPlanningDtos.PoolPlanSplitRequest request) {
        FltSeasonPoolPlan src = poolPlanMapper.selectById(request.getPlanId());
        if (src == null) {
            throw new BusinessException(404, "运力池计划不存在");
        }
        List<FltSeasonPoolPlan> results = new ArrayList<>();
        if (request.getSplitDate() != null) {
            LocalDate split = request.getSplitDate();
            if (!split.isAfter(src.getStartDate()) || split.isAfter(src.getEndDate())) {
                throw new BusinessException(400, "拆分日期必须位于原计划起止日期区间内部");
            }
            deletePoolPlan(src.getId());
            results.add(cloneAndExpand(src, src.getStartDate(), split.minusDays(1), src.getFltWeekBj()));
            results.add(cloneAndExpand(src, split, src.getEndDate(), src.getFltWeekBj()));
            return results;
        }
        if (request.getTargetWeeks() != null && !request.getTargetWeeks().isEmpty()) {
            deletePoolPlan(src.getId());
            for (String w : request.getTargetWeeks()) {
                results.add(cloneAndExpand(src, src.getStartDate(), src.getEndDate(), w.trim()));
            }
            return results;
        }
        throw new BusinessException(400, "请指定拆分日期或目标周班期");
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int generatePoolForPlan(Long planId) {
        FltSeasonPoolPlan plan = poolPlanMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(404, "运力池计划不存在");
        }
        poolMapper.delete(new LambdaQueryWrapper<FltSeasonPool>().eq(FltSeasonPool::getPlanId, planId));
        poolStatisMapper.delete(new LambdaQueryWrapper<FltSeasonPoolStatis>().eq(FltSeasonPoolStatis::getPlanId, planId));

        List<FlightPlanningDtos.PoolStopLegInput> stops = parseStops(plan.getStopsJson());
        if (stops.isEmpty()) {
            return 0;
        }
        String carrier = plan.getFlightCarrierNo().substring(0, 2);
        String flightNo = plan.getFlightCarrierNo().substring(2);
        Map<Integer, Integer> weekCounter = new HashMap<>();
        int inserted = 0;

        for (LocalDate d = plan.getStartDate(); !d.isAfter(plan.getEndDate()); d = d.plusDays(1)) {
            int dow = d.getDayOfWeek().getValue();
            if (plan.getFltWeekBj() == null || plan.getFltWeekBj().indexOf((char) ('0' + dow)) < 0) {
                continue;
            }
            weekCounter.merge(dow, 1, Integer::sum);
            String groupKey = plan.getId() + "-" + d;
            for (int i = 0; i < stops.size(); i++) {
                FlightPlanningDtos.PoolStopLegInput st = stops.get(i);
                int depOff = st.getDepDayOffset() != null ? st.getDepDayOffset() : 0;
                int arrOff = st.getArrDayOffset() != null ? st.getArrDayOffset() : 0;
                LocalDateTime depBj = LocalDateTime.of(d.plusDays(depOff), st.getDepTimeBj());
                LocalDateTime arrBj = LocalDateTime.of(d.plusDays(arrOff), st.getArrTimeBj());
                if (!arrBj.isAfter(depBj)) {
                    arrBj = arrBj.plusDays(1);
                }
                LocalDateTime depUtc = depBj.minusHours(8);
                LocalDateTime arrUtc = arrBj.minusHours(8);

                FltSeasonPool row = new FltSeasonPool();
                row.setTenantId(plan.getTenantId());
                row.setPlanId(plan.getId());
                row.setFlightSession(plan.getFlightSession());
                row.setRegionCode(plan.getRegionCode());
                row.setFltRoute(plan.getFltRoute());
                row.setFltWeek(dow);
                row.setCarrierCode(carrier);
                row.setFlightNo(flightNo);
                row.setFlightDate(d);
                row.setFlightSegDate(depBj.toLocalDate());
                row.setActype(plan.getActype());
                row.setDepAirportCode(upper(st.getDepAirport()));
                row.setArrAirportCode(upper(st.getArrAirport()));
                row.setDepTimeBj(depBj);
                row.setArrTimeBj(arrBj);
                row.setDepTimeUtc(depUtc);
                row.setArrTimeUtc(arrUtc);
                row.setDepTimeLc(timeZoneService != null ? timeZoneService.utcToLc(row.getDepAirportCode(), depUtc) : depBj);
                row.setArrTimeLc(timeZoneService != null ? timeZoneService.utcToLc(row.getArrAirportCode(), arrUtc) : arrBj);
                row.setDri(plan.getDri());
                row.setSerialNo(i + 1);
                row.setPoolPlanGroupKey(groupKey);
                poolMapper.insert(row);
                inserted++;
            }
        }

        for (Map.Entry<Integer, Integer> entry : weekCounter.entrySet()) {
            FltSeasonPoolStatis st = new FltSeasonPoolStatis();
            st.setTenantId(plan.getTenantId());
            st.setPlanId(plan.getId());
            st.setFltWeek(entry.getKey());
            st.setTotalNum(entry.getValue());
            poolStatisMapper.insert(st);
        }
        return inserted;
    }

    /** {@inheritDoc} */
    @Override
    public List<FltSeasonPool> listPoolsByDateRange(String flightSession, LocalDate startDate, LocalDate endDate) {
        return poolMapper.selectList(new LambdaQueryWrapper<FltSeasonPool>()
                .eq(FltSeasonPool::getFlightSession, upper(flightSession))
                .ge(FltSeasonPool::getFlightDate, startDate)
                .le(FltSeasonPool::getFlightDate, endDate)
                .orderByAsc(FltSeasonPool::getDepTimeBj, FltSeasonPool::getSerialNo));
    }

    /** 校验 2~6 段闭环航线（段间连续且末站回到首站） */
    static void validateClosedLoop(List<FlightPlanningDtos.LoopLegItem> legs) {
        if (legs == null || legs.size() < 2 || legs.size() > 6) {
            throw new BusinessException(400, "闭环航线必须包含 2~6 个航段");
        }
        for (int i = 0; i < legs.size(); i++) {
            String dep = legs.get(i).getDepAirport().trim().toUpperCase(Locale.ROOT);
            String arr = legs.get(i).getArrAirport().trim().toUpperCase(Locale.ROOT);
            if (dep.equals(arr)) {
                throw new BusinessException(400, "闭环航段起降站不能相同: " + dep);
            }
            if (i > 0) {
                String prevArr = legs.get(i - 1).getArrAirport().trim().toUpperCase(Locale.ROOT);
                if (!prevArr.equals(dep)) {
                    throw new BusinessException(400, "闭环航线站序不连续: " + prevArr + " != " + dep);
                }
            }
        }
        String firstDep = legs.get(0).getDepAirport().trim().toUpperCase(Locale.ROOT);
        String lastArr = legs.get(legs.size() - 1).getArrAirport().trim().toUpperCase(Locale.ROOT);
        if (!firstDep.equals(lastArr)) {
            throw new BusinessException(400, "闭环航线未首尾闭合: 起点 " + firstDep + " != 终点 " + lastArr);
        }
    }

    /** 逐站校验航权存在性 + 国内(plan>=source)与国际SAL(唯一且精确==)时刻合规 */
    private List<String> validateRightsAndStationTimes(String session, String carrierFlight,
                                                       List<FlightPlanningDtos.PoolStopLegInput> stops) {
        List<String> warnings = new ArrayList<>();
        // 1. 航权校验
        List<FltSeasonApply> applies = seasonApplyMapper.selectList(new LambdaQueryWrapper<FltSeasonApply>()
                .eq(FltSeasonApply::getFlightSession, session)
                .and(w -> w.eq(FltSeasonApply::getDepFlightNo, carrierFlight)
                        .or().eq(FltSeasonApply::getArrFlightNo, carrierFlight)));
        if (applies.isEmpty()) {
            warnings.add("航班 " + carrierFlight + " 在航季 " + session + " 航权中不存在");
        }

        // 2. 逐站时刻校验
        for (FlightPlanningDtos.PoolStopLegInput stop : stops) {
            checkStationTime(session, carrierFlight, upper(stop.getDepAirport()), stop.getDepTimeBj(), true, warnings);
            checkStationTime(session, carrierFlight, upper(stop.getArrAirport()), stop.getArrTimeBj(), false, warnings);
        }
        return warnings;
    }

    private void checkStationTime(String session, String carrierFlight, String airportCode,
                                  LocalTime planTimeBj, boolean isDep, List<String> warnings) {
        FltAirport ap = airportMapper.selectOne(new LambdaQueryWrapper<FltAirport>()
                .eq(FltAirport::getAirportCode, airportCode).last("LIMIT 1"));
        boolean isDomestic = ap == null || "D".equalsIgnoreCase(ap.getDi());
        if (isDomestic) {
            List<FltSeasonFlightTime> domList = domesticTimeMapper.selectList(
                    new LambdaQueryWrapper<FltSeasonFlightTime>()
                            .eq(FltSeasonFlightTime::getFlightSession, session)
                            .eq(FltSeasonFlightTime::getFlightCarrierNo, carrierFlight));
            if (domList.isEmpty()) {
                return; // 未录国内时刻时不强行告警（仅针对已存在时刻核对合规性）
            }
            List<Long> ids = domList.stream().map(FltSeasonFlightTime::getId).toList();
            List<FltSeasonFlightTimeDetail> details = domesticDetailMapper.selectList(
                    new LambdaQueryWrapper<FltSeasonFlightTimeDetail>().in(FltSeasonFlightTimeDetail::getFltTimeId, ids));
            for (FltSeasonFlightTimeDetail d : details) {
                if (isDep && airportCode.equals(d.getDepAirportCode()) && planTimeBj.isBefore(d.getStdTimeBjs())) {
                    warnings.add("国内站 " + airportCode + " 起飞时刻早于批复时刻 " + d.getStdTimeBjs());
                }
                if (!isDep && airportCode.equals(d.getArrAirportCode()) && planTimeBj.isBefore(d.getStaTimeBjs())) {
                    warnings.add("国内站 " + airportCode + " 到达时刻早于批复时刻 " + d.getStaTimeBjs());
                }
            }
        } else {
            // 国际/港澳站查最新确认 SAL（或操作态 SAL）要求唯一且精确相等
            FltSeasonAirportScrVersion latestSal = scrVersionMapper.selectOne(
                    new LambdaQueryWrapper<FltSeasonAirportScrVersion>()
                            .eq(FltSeasonAirportScrVersion::getFlightSession, session)
                            .eq(FltSeasonAirportScrVersion::getScrType, "SAL")
                            .orderByDesc(FltSeasonAirportScrVersion::getId)
                            .last("LIMIT 1"));
            LambdaQueryWrapper<FltSeasonAirportScr> q = new LambdaQueryWrapper<FltSeasonAirportScr>()
                    .eq(FltSeasonAirportScr::getFlightSession, session)
                    .eq(FltSeasonAirportScr::getScrType, "SAL")
                    .eq(FltSeasonAirportScr::getScrAirport, airportCode)
                    .and(w -> w.eq(FltSeasonAirportScr::getFirstFltNo, carrierFlight)
                            .or().eq(FltSeasonAirportScr::getSecondFltNo, carrierFlight));
            if (latestSal != null) {
                q.eq(FltSeasonAirportScr::getIsVersion, "Y").eq(FltSeasonAirportScr::getVersionId, latestSal.getId());
            } else {
                q.eq(FltSeasonAirportScr::getIsVersion, "N");
            }
            List<FltSeasonAirportScr> salList = airportScrMapper.selectList(q);
            if (salList.size() > 1) {
                warnings.add("国际站 " + airportCode + " 命中多条 SAL 时刻记录(" + salList.size() + "条)");
            } else if (salList.size() == 1) {
                FltSeasonAirportScr sal = salList.get(0);
                LocalTime salTimeBj = isDep ? sal.getDepTimeBj() : sal.getArrTimeBj();
                if (salTimeBj != null && !planTimeBj.equals(salTimeBj)) {
                    warnings.add("国际站 " + airportCode + (isDep ? "离港" : "到港") + "时刻 " + planTimeBj
                            + " 与 SAL 时刻 " + salTimeBj + " 不一致");
                }
            }
        }
    }

    private FltSeasonPoolPlan cloneAndExpand(FltSeasonPoolPlan src, LocalDate start, LocalDate end, String weekBj) {
        FltSeasonPoolPlan copy = new FltSeasonPoolPlan();
        BeanUtils.copyProperties(src, copy);
        copy.setId(null);
        copy.setStartDate(start);
        copy.setEndDate(end);
        copy.setFltWeekBj(weekBj);
        copy.setFltWeekUtc(weekBj);
        copy.setFltWeekLc(weekBj);
        poolPlanMapper.insert(copy);
        int cnt = generatePoolForPlan(copy.getId());
        if (cnt == 0) {
            throw new BusinessException(400, "拆分后的子计划在日期与班期下无任何有效航班");
        }
        return copy;
    }

    private List<FlightPlanningDtos.PoolStopLegInput> parseStops(String json) {
        try {
            return MAPPER.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String toJson(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
