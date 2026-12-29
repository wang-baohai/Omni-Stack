package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltAircraftPayloadTemplate;
import com.omni.flight.entity.FltDynamicFlight;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltPayload;
import com.omni.flight.entity.FltSchedule;
import com.omni.flight.entity.FltScheduleLeg;
import com.omni.flight.entity.FltScheduleLog;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltPayloadMapper;
import com.omni.flight.mapper.FltScheduleLegMapper;
import com.omni.flight.mapper.FltScheduleLogMapper;
import com.omni.flight.mapper.FltScheduleMapper;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightScheduleService;
import com.omni.flight.service.FlightTimeZoneService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 数据驱动班期计划服务实现（WP-01 以新换旧替换硬编码排班器）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightScheduleServiceImpl implements FlightScheduleService {

    private static final BigDecimal VOLUME_FACTOR = new BigDecimal("0.006");
    private static final BigDecimal DEFAULT_FALLBACK_WEIGHT = new BigDecimal("15000.000");
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper().findAndRegisterModules();

    private final FltScheduleMapper scheduleMapper;
    private final FltScheduleLegMapper scheduleLegMapper;
    private final FltScheduleLogMapper scheduleLogMapper;
    private final FltDynamicFlightMapper dynamicFlightMapper;
    private final FltDynamicLegMapper dynamicLegMapper;
    private final FltPayloadMapper payloadMapper;
    private final FltAircraftPayloadTemplateMapper templateMapper;
    private final FlightAirportService airportService;
    private final FlightTimeZoneService timeZoneService;
    private final ReliableMessageRelay reliableMessageRelay;

    /** {@inheritDoc} */
    @Override
    public PageResult<FlightSsotDtos.ScheduleVO> pageSchedules(int pageNum, int pageSize,
                                                               String schType, String carrierCode,
                                                               String flightNo, Integer valid) {
        LambdaQueryWrapper<FltSchedule> wrapper = new LambdaQueryWrapper<FltSchedule>()
                .orderByAsc(FltSchedule::getCarrierCode, FltSchedule::getFlightNo, FltSchedule::getPlanStartDate);
        if (StringUtils.hasText(schType)) {
            wrapper.eq(FltSchedule::getSchType, upper(schType));
        }
        if (StringUtils.hasText(carrierCode)) {
            wrapper.eq(FltSchedule::getCarrierCode, upper(carrierCode));
        }
        if (StringUtils.hasText(flightNo)) {
            wrapper.like(FltSchedule::getFlightNo, flightNo.trim());
        }
        if (valid != null) {
            wrapper.eq(FltSchedule::getValid, valid);
        }
        Page<FltSchedule> page = scheduleMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<FlightSsotDtos.ScheduleVO> vos = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(vos, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public FlightSsotDtos.ScheduleVO getSchedule(Long id) {
        FltSchedule entity = scheduleMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "班期计划不存在");
        }
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSsotDtos.ScheduleVO saveSchedule(Long id, FlightSsotDtos.ScheduleSaveRequest request) {
        String schType = upper(request.getSchType());
        String carrier = upper(request.getCarrierCode());
        String flightNo = request.getFlightNo().trim();
        String weekDays = normalizeWeekDays(request.getWeekDays());
        if (request.getPlanEndDate() != null && request.getPlanEndDate().isBefore(request.getPlanStartDate())) {
            throw new BusinessException(400, "计划失效日期不能早于生效日期");
        }
        if ("RFS".equals(schType) && !"T".equalsIgnoreCase(request.getFlightCategory())) {
            request.setFlightCategory("T");
        }
        validateScheduleLegs(request.getLegs());
        validateScheduleConflict(id, carrier, flightNo, request.getPlanStartDate(), request.getPlanEndDate(), weekDays);

        StringBuilder voyage = new StringBuilder(upper(request.getLegs().get(0).getDepAirportCode()));
        boolean anyIntl = false;
        for (FlightSsotDtos.ScheduleLegInput leg : request.getLegs()) {
            String dep = upper(leg.getDepAirportCode());
            String arr = upper(leg.getArrAirportCode());
            voyage.append('-').append(arr);
            if (safeIsInternational(dep, arr)) {
                anyIntl = true;
            }
        }

        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltSchedule entity;
        String oldJson = null;
        String opeType;
        if (id != null) {
            entity = scheduleMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "班期计划不存在");
            }
            oldJson = toJson(toVO(entity));
            opeType = "UPDATE";
        } else {
            entity = new FltSchedule();
            entity.setTenantId(tenantId);
            opeType = "CREATE";
        }

        entity.setSchType(schType);
        entity.setCarrierCode(carrier);
        entity.setFlightNo(flightNo);
        entity.setDi(anyIntl ? "I" : "D");
        entity.setFlightCategory(StringUtils.hasText(request.getFlightCategory()) ? upper(request.getFlightCategory()) : "P");
        entity.setPlanVoyage(voyage.toString());
        entity.setActypeGroup(upper(request.getLegs().get(0).getActype()));
        entity.setDefaultAircraftNo(StringUtils.hasText(request.getDefaultAircraftNo()) ? upper(request.getDefaultAircraftNo()) : null);
        entity.setPlanStartDate(request.getPlanStartDate());
        entity.setPlanEndDate(request.getPlanEndDate());
        entity.setWeekDays(weekDays);
        entity.setIsAutoGenerate(request.getIsAutoGenerate() != null ? request.getIsAutoGenerate() : 1);
        entity.setValid(request.getValid() != null ? request.getValid() : 1);
        entity.setRemarks(request.getRemarks());

        if (id != null) {
            scheduleMapper.updateById(entity);
            scheduleLegMapper.delete(new LambdaQueryWrapper<FltScheduleLeg>()
                    .eq(FltScheduleLeg::getScheduleId, entity.getId()));
        } else {
            scheduleMapper.insert(entity);
        }

        for (int i = 0; i < request.getLegs().size(); i++) {
            FlightSsotDtos.ScheduleLegInput input = request.getLegs().get(i);
            String dep = upper(input.getDepAirportCode());
            String arr = upper(input.getArrAirportCode());
            FltScheduleLeg leg = new FltScheduleLeg();
            leg.setTenantId(tenantId);
            leg.setScheduleId(entity.getId());
            leg.setLegSeq(i + 1);
            leg.setDepAirportCode(dep);
            leg.setArrAirportCode(arr);
            leg.setDi(safeIsInternational(dep, arr) ? "I" : "D");
            leg.setActype(upper(input.getActype()));
            leg.setStdTimeLc(input.getStdTimeLc());
            leg.setStaTimeLc(input.getStaTimeLc());
            leg.setDepDayOffset(input.getDepDayOffset() != null ? input.getDepDayOffset() : 0);
            leg.setArrDayOffset(input.getArrDayOffset() != null ? input.getArrDayOffset() : 0);
            leg.setDurationMinutes(input.getDurationMinutes());
            scheduleLegMapper.insert(leg);
        }

        FlightSsotDtos.ScheduleVO savedVo = toVO(entity);
        recordScheduleLog(entity, opeType, oldJson, toJson(savedVo),
                opeType + " 航程=" + entity.getPlanVoyage() + " 班期=" + weekDays);
        return savedVo;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSsotDtos.ScheduleVO toggleValid(Long id, boolean valid) {
        FltSchedule entity = scheduleMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "班期计划不存在");
        }
        String oldJson = toJson(entity);
        entity.setValid(valid ? 1 : 0);
        scheduleMapper.updateById(entity);
        recordScheduleLog(entity, "TOGGLE", oldJson, toJson(entity), "切换启停状态 valid=" + entity.getValid());
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSchedule(Long id) {
        FltSchedule entity = scheduleMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "班期计划不存在");
        }
        String oldJson = toJson(toVO(entity));
        scheduleLegMapper.delete(new LambdaQueryWrapper<FltScheduleLeg>().eq(FltScheduleLeg::getScheduleId, id));
        scheduleMapper.deleteById(id);
        recordScheduleLog(entity, "DELETE", oldJson, null, "删除班期 " + entity.getCarrierCode() + entity.getFlightNo());
    }

    /** {@inheritDoc} */
    @Override
    public List<FltScheduleLog> listLogs(Long scheduleId) {
        return scheduleLogMapper.selectList(new LambdaQueryWrapper<FltScheduleLog>()
                .eq(FltScheduleLog::getScheduleId, scheduleId)
                .orderByDesc(FltScheduleLog::getOpeTime, FltScheduleLog::getId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSsotDtos.ScheduleExecuteResult executeSchedules(FlightSsotDtos.ScheduleExecuteRequest request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessException(400, "结束日期不能早于开始日期");
        }
        LambdaQueryWrapper<FltSchedule> wrapper = new LambdaQueryWrapper<FltSchedule>()
                .eq(FltSchedule::getValid, 1)
                .orderByAsc(FltSchedule::getCarrierCode, FltSchedule::getFlightNo);
        if (StringUtils.hasText(request.getSchType())) {
            wrapper.eq(FltSchedule::getSchType, upper(request.getSchType()));
        }
        if (StringUtils.hasText(request.getCarrierCode())) {
            wrapper.eq(FltSchedule::getCarrierCode, upper(request.getCarrierCode()));
        }
        if (StringUtils.hasText(request.getFlightNo())) {
            wrapper.eq(FltSchedule::getFlightNo, request.getFlightNo().trim());
        }
        List<FltSchedule> schedules = scheduleMapper.selectList(wrapper);
        Long tenantId = ServiceIdentityContext.requireTenantId();

        int totalNum = 0;
        int successNum = 0;
        int skipNum = 0;
        int failNum = 0;
        int createdLegs = 0;
        int createdPayloads = 0;
        List<FlightSsotDtos.ScheduleExecuteDetail> details = new ArrayList<>();

        for (FltSchedule schedule : schedules) {
            List<FltScheduleLeg> schLegs = scheduleLegMapper.selectList(new LambdaQueryWrapper<FltScheduleLeg>()
                    .eq(FltScheduleLeg::getScheduleId, schedule.getId())
                    .orderByAsc(FltScheduleLeg::getLegSeq));
            if (schLegs.isEmpty()) {
                continue;
            }
            LocalDate effectiveStart = request.getStartDate().isAfter(schedule.getPlanStartDate())
                    ? request.getStartDate() : schedule.getPlanStartDate();
            LocalDate effectiveEnd = (schedule.getPlanEndDate() != null && schedule.getPlanEndDate().isBefore(request.getEndDate()))
                    ? schedule.getPlanEndDate() : request.getEndDate();
            if (effectiveEnd.isBefore(effectiveStart)) {
                continue;
            }

            for (LocalDate date = effectiveStart; !date.isAfter(effectiveEnd); date = date.plusDays(1)) {
                String dow = String.valueOf(date.getDayOfWeek().getValue());
                if (schedule.getWeekDays() == null || !schedule.getWeekDays().contains(dow)) {
                    continue;
                }
                totalNum++;
                try {
                    FltDynamicFlight existingFlight = dynamicFlightMapper.selectOne(
                            new LambdaQueryWrapper<FltDynamicFlight>()
                                    .eq(FltDynamicFlight::getCarrierCode, schedule.getCarrierCode())
                                    .eq(FltDynamicFlight::getFlightNo, schedule.getFlightNo())
                                    .eq(FltDynamicFlight::getFlightDate, date)
                                    .last("LIMIT 1"));
                    if (existingFlight != null) {
                        if (!request.isReconstruct()) {
                            skipNum++;
                            details.add(new FlightSsotDtos.ScheduleExecuteDetail(
                                    schedule.getCarrierCode(), schedule.getFlightNo(), date,
                                    schedule.getPlanVoyage(), "SKIP", "航班已存在且未开启强制重建"));
                            continue;
                        }
                        if (Integer.valueOf(1).equals(existingFlight.getIsManualLock())) {
                            skipNum++;
                            details.add(new FlightSsotDtos.ScheduleExecuteDetail(
                                    schedule.getCarrierCode(), schedule.getFlightNo(), date,
                                    schedule.getPlanVoyage(), "SKIP", "航班已人工锁定，跳过重建保护"));
                            continue;
                        }
                        // 未锁定且允许重建：清理旧动态航段与业载后重新生成
                        List<FltDynamicLeg> oldLegs = dynamicLegMapper.selectList(
                                new LambdaQueryWrapper<FltDynamicLeg>().eq(FltDynamicLeg::getFlightId, existingFlight.getId()));
                        for (FltDynamicLeg oldLeg : oldLegs) {
                            payloadMapper.delete(new LambdaQueryWrapper<FltPayload>().eq(FltPayload::getDynamicLegId, oldLeg.getId()));
                            dynamicLegMapper.deleteById(oldLeg.getId());
                        }
                        dynamicFlightMapper.deleteById(existingFlight.getId());
                    }

                    // 同样检查是否存在无 flight_id 的历史孤立航段（确保与存量数据完全幂等）
                    if (existingFlight == null) {
                        FltScheduleLeg firstSchLeg = schLegs.get(0);
                        FltDynamicLeg orphanLeg = dynamicLegMapper.selectOne(new LambdaQueryWrapper<FltDynamicLeg>()
                                .eq(FltDynamicLeg::getCarrierCode, schedule.getCarrierCode())
                                .eq(FltDynamicLeg::getFlightNo, schedule.getFlightNo())
                                .eq(FltDynamicLeg::getFlightDate, date)
                                .eq(FltDynamicLeg::getDepAirportCode, firstSchLeg.getDepAirportCode())
                                .eq(FltDynamicLeg::getArrAirportCode, firstSchLeg.getArrAirportCode())
                                .last("LIMIT 1"));
                        if (orphanLeg != null) {
                            if (!request.isReconstruct() || Integer.valueOf(1).equals(orphanLeg.getIsManualLock())) {
                                skipNum++;
                                details.add(new FlightSsotDtos.ScheduleExecuteDetail(
                                        schedule.getCarrierCode(), schedule.getFlightNo(), date,
                                        schedule.getPlanVoyage(), "SKIP",
                                        Integer.valueOf(1).equals(orphanLeg.getIsManualLock())
                                                ? "存量航段已人工锁定，跳过重建" : "存量航段已存在"));
                                continue;
                            }
                            payloadMapper.delete(new LambdaQueryWrapper<FltPayload>().eq(FltPayload::getDynamicLegId, orphanLeg.getId()));
                            dynamicLegMapper.deleteById(orphanLeg.getId());
                        }
                    }

                    int[] counters = generateFlightFromSchedule(tenantId, schedule, schLegs, date);
                    createdLegs += counters[0];
                    createdPayloads += counters[1];
                    successNum++;
                    details.add(new FlightSsotDtos.ScheduleExecuteDetail(
                            schedule.getCarrierCode(), schedule.getFlightNo(), date,
                            schedule.getPlanVoyage(), "SUCCESS", "已生成 " + counters[0] + " 个航段"));
                } catch (Exception ex) {
                    failNum++;
                    log.warn("班期展开失败: {}{} {}", schedule.getCarrierCode(), schedule.getFlightNo(), date, ex);
                    details.add(new FlightSsotDtos.ScheduleExecuteDetail(
                            schedule.getCarrierCode(), schedule.getFlightNo(), date,
                            schedule.getPlanVoyage(), "FAIL", ex.getMessage()));
                }
            }
        }

        log.info("班期批量执行完成: tenantId={}, range={}~{}, total={}, success={}, skip={}, fail={}, createdLegs={}, createdPayloads={}",
                tenantId, request.getStartDate(), request.getEndDate(), totalNum, successNum, skipNum, failNum, createdLegs, createdPayloads);
        return new FlightSsotDtos.ScheduleExecuteResult(
                totalNum, successNum, skipNum, failNum, createdLegs, createdPayloads, details);
    }

    private int[] generateFlightFromSchedule(Long tenantId, FltSchedule schedule,
                                             List<FltScheduleLeg> schLegs, LocalDate flightDate) {
        FltDynamicFlight main = new FltDynamicFlight();
        main.setTenantId(tenantId);
        main.setCarrierCode(schedule.getCarrierCode());
        main.setFlightNo(schedule.getFlightNo());
        main.setFlightDate(flightDate);
        main.setOriAirportCode(schLegs.get(0).getDepAirportCode());
        main.setDestAirportCode(schLegs.get(schLegs.size() - 1).getArrAirportCode());
        main.setVoyage(schedule.getPlanVoyage());
        main.setActypeGroup(schedule.getActypeGroup());
        main.setFlightType("N");
        main.setLoadType(schedule.getFlightCategory());
        main.setDi(schedule.getDi());
        main.setWholeStatus("NORMAL");
        main.setIsSpa("SPA".equals(schedule.getSchType()) ? 1 : 0);
        main.setIsManualLock(0);
        main.setDataSource("SCHEDULE");
        main.setLastSourceTime(LocalDateTime.now());
        main.setRemark("班期计划自动生成");
        dynamicFlightMapper.insert(main);

        int legCount = 0;
        int payloadCount = 0;
        int n = schLegs.size();
        for (int i = 0; i < n; i++) {
            FltScheduleLeg startLeg = schLegs.get(i);
            for (int j = i; j < n; j++) {
                FltScheduleLeg endLeg = schLegs.get(j);
                boolean isPhysical = (i == j);
                LocalDateTime depLc = LocalDateTime.of(
                        flightDate.plusDays(startLeg.getDepDayOffset() != null ? startLeg.getDepDayOffset() : 0),
                        startLeg.getStdTimeLc());
                LocalDateTime arrLc = LocalDateTime.of(
                        flightDate.plusDays(endLeg.getArrDayOffset() != null ? endLeg.getArrDayOffset() : 0),
                        endLeg.getStaTimeLc());

                FltDynamicLeg leg = new FltDynamicLeg();
                leg.setTenantId(tenantId);
                leg.setFlightId(main.getId());
                leg.setCarrierCode(schedule.getCarrierCode());
                leg.setFlightNo(schedule.getFlightNo());
                leg.setFlightDate(flightDate);
                leg.setDepFlightDateLc(depLc.toLocalDate());
                leg.setArrFlightDateLc(arrLc.toLocalDate());
                leg.setDepAirportCode(startLeg.getDepAirportCode());
                leg.setArrAirportCode(endLeg.getArrAirportCode());
                leg.setSerialNo(i + 1);
                leg.setLegType(isPhysical ? "PHYSICAL" : "LOGICAL");
                leg.setSeqNo((i + 1) + String.valueOf(j + 2));
                leg.setActype(startLeg.getActype());
                leg.setAircraftNo(schedule.getDefaultAircraftNo());
                leg.setFlightCategory(schedule.getFlightCategory());
                leg.setFlightStatus("NORMAL");
                leg.setDi(isPhysical ? startLeg.getDi() : (safeIsInternational(startLeg.getDepAirportCode(), endLeg.getArrAirportCode()) ? "I" : "D"));
                leg.setPlanDepTimeLc(depLc);
                leg.setPlanArrTimeLc(arrLc);
                if (timeZoneService != null) {
                    leg.setPlanDepTimeUtc(timeZoneService.lcToUtc(leg.getDepAirportCode(), depLc));
                    leg.setPlanArrTimeUtc(timeZoneService.lcToUtc(leg.getArrAirportCode(), arrLc));
                    leg.setDepTimeZone(timeZoneService.resolveOffsetString(leg.getDepAirportCode(), depLc));
                    leg.setArrTimeZone(timeZoneService.resolveOffsetString(leg.getArrAirportCode(), arrLc));
                }
                leg.setIsSharedLeg(0);
                leg.setHasActypeChange(0);
                leg.setIsManualLock(0);
                leg.setDataSource("SCHEDULE");
                leg.setRecCount(1);
                leg.setRemark("班期计划自动生成");
                dynamicLegMapper.insert(leg);
                legCount++;

                if (initPayloadForLeg(tenantId, leg)) {
                    payloadCount++;
                }
                publishGeneratedEvent(leg);
            }
        }
        return new int[]{legCount, payloadCount};
    }

    private boolean initPayloadForLeg(Long tenantId, FltDynamicLeg leg) {
        FltAircraftPayloadTemplate tpl = templateMapper.selectOne(new LambdaQueryWrapper<FltAircraftPayloadTemplate>()
                .eq(FltAircraftPayloadTemplate::getActype, leg.getActype())
                .eq(FltAircraftPayloadTemplate::getDepAirportCode, leg.getDepAirportCode())
                .eq(FltAircraftPayloadTemplate::getArrAirportCode, leg.getArrAirportCode())
                .eq(FltAircraftPayloadTemplate::getStatus, "NORMAL")
                .last("LIMIT 1"));
        if (tpl == null) {
            tpl = templateMapper.selectOne(new LambdaQueryWrapper<FltAircraftPayloadTemplate>()
                    .eq(FltAircraftPayloadTemplate::getActype, leg.getActype())
                    .isNull(FltAircraftPayloadTemplate::getDepAirportCode)
                    .eq(FltAircraftPayloadTemplate::getStatus, "NORMAL")
                    .last("LIMIT 1"));
        }
        BigDecimal maxWeight = tpl != null ? tpl.getDefaultMaxWeight() : DEFAULT_FALLBACK_WEIGHT;
        BigDecimal maxVolume = tpl != null && tpl.getDefaultMaxVolume() != null
                && tpl.getDefaultMaxVolume().compareTo(BigDecimal.ZERO) > 0
                ? tpl.getDefaultMaxVolume()
                : maxWeight.multiply(VOLUME_FACTOR);

        FltPayload payload = new FltPayload();
        payload.setTenantId(tenantId);
        payload.setDynamicLegId(leg.getId());
        payload.setMaxWeight(maxWeight.setScale(3, RoundingMode.HALF_UP));
        payload.setMaxVolume(maxVolume.setScale(3, RoundingMode.HALF_UP));
        payload.setPassengerNum(tpl != null && tpl.getDefaultPassengerNum() != null ? tpl.getDefaultPassengerNum() : 0);
        payload.setBaggageWeight(tpl != null && tpl.getDefaultBaggageWeight() != null
                ? tpl.getDefaultBaggageWeight().setScale(3, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
        payload.setBaggageVolume(tpl != null && tpl.getDefaultBaggageVolume() != null
                ? tpl.getDefaultBaggageVolume().setScale(3, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP));
        payload.setSourceType("PAYLOAD_INFO");
        payloadMapper.insert(payload);
        return true;
    }

    private void publishGeneratedEvent(FltDynamicLeg leg) {
        if (reliableMessageRelay == null) {
            return;
        }
        Long tenantId = leg.getTenantId() != null ? leg.getTenantId() : ServiceIdentityContext.requireTenantId();
        String eventId = "flt-sch-" + leg.getId() + "-" + UUID.randomUUID();
        FlightDtos.FlightDynamicChangedEvent event = new FlightDtos.FlightDynamicChangedEvent(
                eventId, FlightDynamicServiceImpl.EVENT_FLIGHT_DYNAMIC_CHANGED, tenantId, leg.getId(),
                leg.getCarrierCode(), leg.getFlightNo(), leg.getFlightDate(),
                leg.getDepAirportCode(), leg.getArrAirportCode(), leg.getActype(),
                leg.getFlightStatus(), leg.getPlanDepTimeLc(), leg.getPlanArrTimeLc(), null,
                List.of("CREATE"), null, leg.getLegType(), leg.getPlanDepTimeUtc(), leg.getPlanArrTimeUtc());
        reliableMessageRelay.send(FlightDynamicServiceImpl.FLIGHT_DOMAIN_BINDING, event, tenantId, eventId);
    }

    private void validateScheduleLegs(List<FlightSsotDtos.ScheduleLegInput> legs) {
        LocalDate refDate = LocalDate.of(2026, 1, 15);
        Instant prevArrUtc = null;
        for (int i = 0; i < legs.size(); i++) {
            FlightSsotDtos.ScheduleLegInput leg = legs.get(i);
            String dep = upper(leg.getDepAirportCode());
            String arr = upper(leg.getArrAirportCode());
            if (dep.equals(arr)) {
                throw new BusinessException(400, "班期第 " + (i + 1) + " 航段起降机场不能相同: " + dep);
            }
            if (i > 0) {
                String prevArr = upper(legs.get(i - 1).getArrAirportCode());
                if (!prevArr.equals(dep)) {
                    throw new BusinessException(400, "班期航段不连续: " + prevArr + " != " + dep);
                }
            }
            LocalDateTime depLc = LocalDateTime.of(
                    refDate.plusDays(leg.getDepDayOffset() != null ? leg.getDepDayOffset() : 0), leg.getStdTimeLc());
            LocalDateTime arrLc = LocalDateTime.of(
                    refDate.plusDays(leg.getArrDayOffset() != null ? leg.getArrDayOffset() : 0), leg.getStaTimeLc());
            Instant depUtc = timeZoneService != null ? timeZoneService.lcToInstant(dep, depLc) : null;
            Instant arrUtc = timeZoneService != null ? timeZoneService.lcToInstant(arr, arrLc) : null;
            if (depUtc != null && arrUtc != null) {
                if (!arrUtc.isAfter(depUtc)) {
                    throw new BusinessException(400, "班期第 " + (i + 1) + " 航段计划到达时刻(UTC)必须晚于起飞时刻(UTC)");
                }
                if (prevArrUtc != null && depUtc.isBefore(prevArrUtc)) {
                    throw new BusinessException(400, "班期第 " + (i + 1) + " 航段起飞时刻不能早于前段到达时刻");
                }
                prevArrUtc = arrUtc;
            } else if (!arrLc.isAfter(depLc)) {
                throw new BusinessException(400, "班期第 " + (i + 1) + " 航段计划到达时刻必须晚于起飞时刻");
            }
        }
    }

    private void validateScheduleConflict(Long excludeId, String carrier, String flightNo,
                                          LocalDate startDate, LocalDate endDate, String weekDays) {
        List<FltSchedule> existing = scheduleMapper.selectList(new LambdaQueryWrapper<FltSchedule>()
                .eq(FltSchedule::getCarrierCode, carrier)
                .eq(FltSchedule::getFlightNo, flightNo)
                .eq(FltSchedule::getValid, 1)
                .ne(excludeId != null, FltSchedule::getId, excludeId));
        for (FltSchedule other : existing) {
            if (hasDateRangeOverlap(startDate, endDate, other.getPlanStartDate(), other.getPlanEndDate())
                    && hasWeekDayOverlap(weekDays, other.getWeekDays())) {
                throw new BusinessException(409,
                        "同航班班期存在日期与周班期冲突: " + carrier + flightNo
                                + " [" + other.getPlanStartDate() + "~"
                                + (other.getPlanEndDate() != null ? other.getPlanEndDate() : "长期")
                                + " 周" + other.getWeekDays() + "]");
            }
        }
    }

    /** 判断两个日期区间（含无限期 endDate=null）是否存在交集 */
    static boolean hasDateRangeOverlap(LocalDate s1, LocalDate e1, LocalDate s2, LocalDate e2) {
        boolean firstBeforeSecond = (e1 != null && e1.isBefore(s2));
        boolean secondBeforeFirst = (e2 != null && e2.isBefore(s1));
        return !firstBeforeSecond && !secondBeforeFirst;
    }

    /** 判断两个周班期位图是否存在任意一天重合 */
    static boolean hasWeekDayOverlap(String w1, String w2) {
        if (w1 == null || w2 == null) {
            return false;
        }
        for (int i = 0; i < w1.length(); i++) {
            if (w2.indexOf(w1.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    private String normalizeWeekDays(String weekDays) {
        Set<Character> chars = new HashSet<>();
        StringBuilder sb = new StringBuilder();
        for (char c : weekDays.trim().toCharArray()) {
            if (c < '1' || c > '7') {
                throw new BusinessException(400, "周班期仅允许 1-7 数字");
            }
            if (!chars.add(c)) {
                throw new BusinessException(400, "周班期包含重复星期: " + c);
            }
        }
        for (char d = '1'; d <= '7'; d++) {
            if (chars.contains(d)) {
                sb.append(d);
            }
        }
        return sb.toString();
    }

    private void recordScheduleLog(FltSchedule entity, String opeType, String oldJson, String newJson, String summary) {
        if (scheduleLogMapper == null) {
            return;
        }
        FltScheduleLog logRow = new FltScheduleLog();
        logRow.setTenantId(entity.getTenantId() != null ? entity.getTenantId() : ServiceIdentityContext.requireTenantId());
        logRow.setScheduleId(entity.getId());
        logRow.setSchType(entity.getSchType());
        logRow.setCarrierCode(entity.getCarrierCode());
        logRow.setFlightNo(entity.getFlightNo());
        logRow.setOpeType(opeType);
        logRow.setOldDataJson(oldJson);
        logRow.setNewDataJson(newJson);
        logRow.setDiffSummary(summary);
        logRow.setOpeBy(resolveCurrentUsername());
        logRow.setOpeTime(LocalDateTime.now());
        scheduleLogMapper.insert(logRow);
    }

    private FlightSsotDtos.ScheduleVO toVO(FltSchedule s) {
        List<FltScheduleLeg> legs = scheduleLegMapper.selectList(new LambdaQueryWrapper<FltScheduleLeg>()
                .eq(FltScheduleLeg::getScheduleId, s.getId())
                .orderByAsc(FltScheduleLeg::getLegSeq));
        List<FlightSsotDtos.ScheduleLegVO> legVos = legs.stream()
                .map(l -> new FlightSsotDtos.ScheduleLegVO(
                        l.getId(), l.getLegSeq(), l.getDepAirportCode(), l.getArrAirportCode(),
                        l.getDi(), l.getActype(), l.getStdTimeLc(), l.getStaTimeLc(),
                        l.getDepDayOffset(), l.getArrDayOffset(), l.getDurationMinutes()))
                .toList();
        return new FlightSsotDtos.ScheduleVO(
                s.getId(), s.getSchType(), s.getCarrierCode(), s.getFlightNo(), s.getDi(),
                s.getFlightCategory(), s.getPlanVoyage(), s.getActypeGroup(), s.getDefaultAircraftNo(),
                s.getPlanStartDate(), s.getPlanEndDate(), s.getWeekDays(),
                s.getIsAutoGenerate(), s.getValid(), s.getRemarks(), s.getVersion(), legVos);
    }

    private boolean safeIsInternational(String dep, String arr) {
        try {
            return airportService != null && airportService.isInternational(dep, arr);
        } catch (Exception ex) {
            return false;
        }
    }

    private String resolveCurrentUsername() {
        try {
            return ServiceIdentityContext.require().username();
        } catch (Exception ex) {
            return "system";
        }
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private String toJson(Object obj) {
        try {
            return JSON_MAPPER.writeValueAsString(obj);
        } catch (Exception ex) {
            return "{}";
        }
    }
}
