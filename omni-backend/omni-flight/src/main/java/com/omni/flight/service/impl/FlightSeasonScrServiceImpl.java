package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltScrLog;
import com.omni.flight.entity.FltSeason;
import com.omni.flight.entity.FltSeasonAirportScr;
import com.omni.flight.entity.FltSeasonAirportScrVersion;
import com.omni.flight.entity.FltSeasonApply;
import com.omni.flight.entity.FltSeasonApplyTime;
import com.omni.flight.entity.FltSeasonFlightTime;
import com.omni.flight.entity.FltSeasonFlightTimeDetail;
import com.omni.flight.mapper.FltScrLogMapper;
import com.omni.flight.mapper.FltSeasonAirportScrMapper;
import com.omni.flight.mapper.FltSeasonAirportScrVersionMapper;
import com.omni.flight.mapper.FltSeasonApplyMapper;
import com.omni.flight.mapper.FltSeasonApplyTimeMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeDetailMapper;
import com.omni.flight.mapper.FltSeasonFlightTimeMapper;
import com.omni.flight.mapper.FltSeasonMapper;
import com.omni.flight.message.SsimScrGenerator;
import com.omni.flight.message.SsimScrMessage;
import com.omni.flight.message.SsimScrParser;
import com.omni.flight.service.FlightSeasonScrService;
import com.omni.flight.service.FlightTimeZoneService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * IATA 航季、航权、国内时刻与境外 SCR 双轨版本协调服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightSeasonScrServiceImpl implements FlightSeasonScrService {

    private static final DateTimeFormatter VER_TIME_FMT = DateTimeFormatter.ofPattern("MMddHHmm");

    private final FltSeasonMapper seasonMapper;
    private final FltSeasonApplyMapper applyMapper;
    private final FltSeasonApplyTimeMapper applyTimeMapper;
    private final FltSeasonFlightTimeMapper domesticTimeMapper;
    private final FltSeasonFlightTimeDetailMapper domesticDetailMapper;
    private final FltSeasonAirportScrMapper airportScrMapper;
    private final FltSeasonAirportScrVersionMapper scrVersionMapper;
    private final FltScrLogMapper scrLogMapper;
    private final SsimScrParser ssimScrParser;
    private final SsimScrGenerator ssimScrGenerator;
    private final FlightTimeZoneService timeZoneService;

    /** {@inheritDoc} */
    @Override
    public List<FltSeason> listSeasons() {
        return seasonMapper.selectList(new LambdaQueryWrapper<FltSeason>()
                .orderByDesc(FltSeason::getStartDate));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltSeason saveSeason(Long id, FlightSeasonScrDtos.SeasonSaveRequest request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessException(400, "航季结束日期不能早于开始日期");
        }
        String seaType = upper(request.getSeaType());
        String session = seaType + String.format("%02d", request.getSeaYear() % 100);
        Long dup = seasonMapper.selectCount(new LambdaQueryWrapper<FltSeason>()
                .eq(FltSeason::getSeasonSession, session)
                .ne(id != null, FltSeason::getId, id));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "航季已存在: " + session);
        }
        FltSeason entity;
        if (id != null) {
            entity = seasonMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "航季记录不存在");
            }
        } else {
            entity = new FltSeason();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setSeaType(seaType);
        entity.setSeaYear(request.getSeaYear());
        entity.setSeasonSession(session);
        entity.setStartDate(request.getStartDate());
        entity.setEndDate(request.getEndDate());
        entity.setRemarks(request.getRemarks());
        if (id != null) {
            seasonMapper.updateById(entity);
        } else {
            seasonMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int autoGenerateSeasons(int yearsAhead) {
        int safeYears = Math.max(1, Math.min(yearsAhead, 5));
        int currentYear = LocalDate.now().getYear();
        Long tenantId = ServiceIdentityContext.requireTenantId();
        int created = 0;
        for (int y = currentYear; y < currentYear + safeYears; y++) {
            LocalDate summerStart = LocalDate.of(y, Month.MARCH, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY));
            LocalDate winterStart = LocalDate.of(y, Month.OCTOBER, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY));
            LocalDate nextSummerStart = LocalDate.of(y + 1, Month.MARCH, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY));
            created += createSeasonIfAbsent(tenantId, "S", y, summerStart, winterStart.minusDays(1));
            created += createSeasonIfAbsent(tenantId, "W", y, winterStart, nextSummerStart.minusDays(1));
        }
        return created;
    }

    /** {@inheritDoc} */
    @Override
    public List<FltSeasonApply> listApplies(String flightSession, String flightNo) {
        LambdaQueryWrapper<FltSeasonApply> wrapper = new LambdaQueryWrapper<FltSeasonApply>()
                .orderByAsc(FltSeasonApply::getPlanPriority, FltSeasonApply::getDepFlightNo);
        if (StringUtils.hasText(flightSession)) {
            wrapper.eq(FltSeasonApply::getFlightSession, upper(flightSession));
        }
        if (StringUtils.hasText(flightNo)) {
            String f = upper(flightNo);
            wrapper.and(w -> w.like(FltSeasonApply::getDepFlightNo, f)
                    .or().like(FltSeasonApply::getArrFlightNo, f));
        }
        return applyMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltSeasonApply saveApply(Long id, FlightSeasonScrDtos.SeasonApplySaveRequest request) {
        String session = upper(request.getFlightSession());
        FltSeason season = seasonMapper.selectOne(new LambdaQueryWrapper<FltSeason>()
                .eq(FltSeason::getSeasonSession, session).last("LIMIT 1"));
        if (season == null) {
            throw new BusinessException(404, "目标航季不存在: " + session);
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltSeasonApply entity;
        if (id != null) {
            entity = applyMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "航权申请不存在");
            }
        } else {
            entity = new FltSeasonApply();
            entity.setTenantId(tenantId);
        }
        entity.setSeasonId(season.getId());
        entity.setFlightSession(session);
        entity.setFltTaskType(request.getFltTaskType());
        entity.setFltLevel(request.getFltLevel());
        entity.setFltAcTypes(request.getFltAcTypes());
        entity.setApplyStartDate(request.getApplyStartDate());
        entity.setApplyEndDate(request.getApplyEndDate());
        entity.setDepFlightNo(upper(request.getDepFlightNo()));
        entity.setDepFlightWeek(request.getDepFlightWeek().trim());
        entity.setArrFlightNo(StringUtils.hasText(request.getArrFlightNo()) ? upper(request.getArrFlightNo()) : null);
        entity.setArrFlightWeek(request.getArrFlightWeek());
        entity.setWeekNum(request.getDepFlightWeek().trim().length());
        entity.setPlanPriority(request.getPlanPriority() != null ? request.getPlanPriority() : 1);
        entity.setFltRoutName(upper(request.getFltRoutName()));
        entity.setServiceType(StringUtils.hasText(request.getServiceType()) ? upper(request.getServiceType()) : "F");
        if (id != null) {
            applyMapper.updateById(entity);
            applyTimeMapper.delete(new LambdaQueryWrapper<FltSeasonApplyTime>()
                    .eq(FltSeasonApplyTime::getApplyId, entity.getId()));
        } else {
            applyMapper.insert(entity);
        }
        if (request.getTimes() != null) {
            for (int i = 0; i < request.getTimes().size(); i++) {
                FlightSeasonScrDtos.SeasonApplyTimeInput t = request.getTimes().get(i);
                FltSeasonApplyTime row = new FltSeasonApplyTime();
                row.setTenantId(tenantId);
                row.setApplyId(entity.getId());
                row.setSerialNo(i + 1);
                row.setAirportCode(upper(t.getAirportCode()));
                row.setTransType(upper(t.getTransType()));
                row.setDeptTime(t.getDeptTime());
                row.setArrTime(t.getArrTime());
                row.setIoADay(t.getIoADay() != null ? t.getIoADay() : 0);
                row.setIoDDay(t.getIoDDay() != null ? t.getIoDDay() : 0);
                applyTimeMapper.insert(row);
            }
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteApply(Long id) {
        if (applyMapper.selectById(id) == null) {
            throw new BusinessException(404, "航权申请不存在");
        }
        applyTimeMapper.delete(new LambdaQueryWrapper<FltSeasonApplyTime>().eq(FltSeasonApplyTime::getApplyId, id));
        applyMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltSeasonFlightTime> listDomesticTimes(String flightSession, String flightCarrierNo) {
        LambdaQueryWrapper<FltSeasonFlightTime> wrapper = new LambdaQueryWrapper<FltSeasonFlightTime>()
                .orderByAsc(FltSeasonFlightTime::getFlightCarrierNo, FltSeasonFlightTime::getStartDate);
        if (StringUtils.hasText(flightSession)) {
            wrapper.eq(FltSeasonFlightTime::getFlightSession, upper(flightSession));
        }
        if (StringUtils.hasText(flightCarrierNo)) {
            wrapper.like(FltSeasonFlightTime::getFlightCarrierNo, upper(flightCarrierNo));
        }
        return domesticTimeMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltSeasonFlightTime saveDomesticTime(Long id, FlightSeasonScrDtos.DomesticFlightTimeSaveRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltSeasonFlightTime entity;
        if (id != null) {
            entity = domesticTimeMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "国内航班时刻不存在");
            }
        } else {
            entity = new FltSeasonFlightTime();
            entity.setTenantId(tenantId);
            entity.setIsConfirm("N");
            entity.setRecordType("MANUAL");
        }
        entity.setFlightSession(upper(request.getFlightSession()));
        entity.setFlightCarrierNo(upper(request.getFlightCarrierNo()));
        entity.setActype(upper(request.getActype()));
        entity.setFltWeek(request.getFltWeek().trim());
        entity.setDri(StringUtils.hasText(request.getDri()) ? upper(request.getDri()) : "D");
        entity.setFlightCategory(StringUtils.hasText(request.getFlightCategory()) ? upper(request.getFlightCategory()) : "P");
        entity.setStartDate(request.getStartDate());
        entity.setEndDate(request.getEndDate());
        if (id != null) {
            domesticTimeMapper.updateById(entity);
            domesticDetailMapper.delete(new LambdaQueryWrapper<FltSeasonFlightTimeDetail>()
                    .eq(FltSeasonFlightTimeDetail::getFltTimeId, entity.getId()));
        } else {
            domesticTimeMapper.insert(entity);
        }
        for (int i = 0; i < request.getDetails().size(); i++) {
            FlightSeasonScrDtos.DomesticTimeDetailInput d = request.getDetails().get(i);
            FltSeasonFlightTimeDetail row = new FltSeasonFlightTimeDetail();
            row.setTenantId(tenantId);
            row.setFltTimeId(entity.getId());
            row.setLegSeq(i + 1);
            row.setDepAirportCode(upper(d.getDepAirportCode()));
            row.setArrAirportCode(upper(d.getArrAirportCode()));
            row.setStdTimeBjs(d.getStdTimeBjs());
            row.setStaTimeBjs(d.getStaTimeBjs());
            row.setStdTimeUtc(d.getStdTimeBjs().minusHours(8));
            row.setStaTimeUtc(d.getStaTimeBjs().minusHours(8));
            row.setIsCross(d.getIsCross() != null ? d.getIsCross() : 0);
            domesticDetailMapper.insert(row);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int confirmDomesticSeason(String flightSession, boolean confirmed) {
        List<FltSeasonFlightTime> rows = domesticTimeMapper.selectList(
                new LambdaQueryWrapper<FltSeasonFlightTime>().eq(FltSeasonFlightTime::getFlightSession, upper(flightSession)));
        for (FltSeasonFlightTime row : rows) {
            row.setIsConfirm(confirmed ? "Y" : "N");
            domesticTimeMapper.updateById(row);
        }
        return rows.size();
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<FlightSeasonScrDtos.AirportScrVO> pageAirportScr(int pageNum, int pageSize,
                                                                       String flightSession, String scrType,
                                                                       String scrAirport, String isVersion,
                                                                       String versionNo, String flightNo) {
        LambdaQueryWrapper<FltSeasonAirportScr> wrapper = new LambdaQueryWrapper<FltSeasonAirportScr>()
                .orderByAsc(FltSeasonAirportScr::getScrAirport, FltSeasonAirportScr::getFirstFltNo,
                        FltSeasonAirportScr::getSecondFltNo, FltSeasonAirportScr::getStartDate);
        if (StringUtils.hasText(flightSession)) {
            wrapper.eq(FltSeasonAirportScr::getFlightSession, upper(flightSession));
        }
        if (StringUtils.hasText(scrType)) {
            wrapper.eq(FltSeasonAirportScr::getScrType, upper(scrType));
        }
        if (StringUtils.hasText(scrAirport)) {
            wrapper.eq(FltSeasonAirportScr::getScrAirport, upper(scrAirport));
        }
        wrapper.eq(FltSeasonAirportScr::getIsVersion, StringUtils.hasText(isVersion) ? upper(isVersion) : "N");
        if (StringUtils.hasText(versionNo)) {
            wrapper.eq(FltSeasonAirportScr::getVersionNo, versionNo.trim());
        }
        if (StringUtils.hasText(flightNo)) {
            String f = upper(flightNo);
            wrapper.and(w -> w.like(FltSeasonAirportScr::getFirstFltNo, f)
                    .or().like(FltSeasonAirportScr::getSecondFltNo, f));
        }
        Page<FltSeasonAirportScr> page = airportScrMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);

        // 查询 SAL 时自动加载同航季最新确认 SHL 版本进行红标差异对比
        Map<String, FltSeasonAirportScr> latestShlIndex = ("SAL".equalsIgnoreCase(scrType) && StringUtils.hasText(flightSession))
                ? loadLatestShlIndex(upper(flightSession), scrAirport) : Map.of();

        List<FlightSeasonScrDtos.AirportScrVO> vos = page.getRecords().stream()
                .map(r -> toScrVO(r, latestShlIndex))
                .toList();
        return new PageResult<>(vos, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSeasonScrDtos.AirportScrVO saveAirportScr(Long id, FlightSeasonScrDtos.AirportScrSaveRequest request) {
        if (!StringUtils.hasText(request.getFirstFltNo()) && !StringUtils.hasText(request.getSecondFltNo())) {
            throw new BusinessException(400, "到港航班号与离港航班号不能同时为空");
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltSeasonAirportScr oldSnapshot = null;
        FltSeasonAirportScr entity;
        if (id != null) {
            entity = airportScrMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "SCR 时刻记录不存在");
            }
            oldSnapshot = new FltSeasonAirportScr();
            BeanUtils.copyProperties(entity, oldSnapshot);
        } else {
            entity = new FltSeasonAirportScr();
            entity.setTenantId(tenantId);
            entity.setStatus("UNSENT");
            entity.setRecordType("MANUAL");
            entity.setIsVersion("N");
        }
        entity.setFlightSession(upper(request.getFlightSession()));
        entity.setScrType(upper(request.getScrType()));
        entity.setScrAirport(upper(request.getScrAirport()));
        entity.setScrActionType(StringUtils.hasText(request.getScrActionType()) ? upper(request.getScrActionType()) : "N");
        entity.setFirstFltNo(StringUtils.hasText(request.getFirstFltNo()) ? upper(request.getFirstFltNo()) : null);
        entity.setFirstFltType(StringUtils.hasText(request.getFirstFltType()) ? upper(request.getFirstFltType()) : "F");
        entity.setSecondFltNo(StringUtils.hasText(request.getSecondFltNo()) ? upper(request.getSecondFltNo()) : null);
        entity.setSecondFltType(StringUtils.hasText(request.getSecondFltType()) ? upper(request.getSecondFltType()) : "F");
        entity.setStartDate(request.getStartDate());
        entity.setEndDate(request.getEndDate());
        entity.setFltWeekUtc(request.getFltWeekUtc().trim());
        entity.setSeatNum(StringUtils.hasText(request.getSeatNum()) ? request.getSeatNum().trim() : "000");
        entity.setFltAcType(upper(request.getFltAcType()));
        entity.setPreAirports(StringUtils.hasText(request.getPreAirports()) ? upper(request.getPreAirports()) : null);
        entity.setArrTimeUtc(request.getArrTimeUtc());
        entity.setNextAirports(StringUtils.hasText(request.getNextAirports()) ? upper(request.getNextAirports()) : null);
        entity.setDepTimeUtc(request.getDepTimeUtc());
        entity.setOverDay(request.getOverDay() != null ? request.getOverDay() : 0);
        entity.setActionRate(request.getActionRate());
        entity.setRemark(request.getRemark());
        fillScrLocalAndBeijingTimes(entity);

        // 若变更动作码为 C，预生成标准 C+R 成对变更报文缓存
        if ("C".equals(entity.getScrActionType()) && oldSnapshot != null) {
            entity.setLastSendInfo(ssimScrGenerator.generateChangePair(oldSnapshot, entity));
        }

        if (id != null) {
            airportScrMapper.updateById(entity);
        } else {
            airportScrMapper.insert(entity);
        }
        Map<String, FltSeasonAirportScr> shlIdx = "SAL".equals(entity.getScrType())
                ? loadLatestShlIndex(entity.getFlightSession(), entity.getScrAirport()) : Map.of();
        return toScrVO(entity, shlIdx);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAirportScr(Long id) {
        if (airportScrMapper.selectById(id) == null) {
            throw new BusinessException(404, "SCR 时刻记录不存在");
        }
        airportScrMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SsimScrMessage parseScrMessage(FlightSeasonScrDtos.ScrParseRequest request) {
        SsimScrMessage parsed = ssimScrParser.parse(request.getRawMessage(), true);
        if (request.isSaveToDb() && !parsed.getFlightLines().isEmpty()) {
            Long tenantId = ServiceIdentityContext.requireTenantId();
            String targetScrType = upper(request.getScrType());
            for (SsimScrMessage.FlightLine line : parsed.getFlightLines()) {
                FltSeasonAirportScr entity = new FltSeasonAirportScr();
                entity.setTenantId(tenantId);
                entity.setFlightSession(parsed.getSeason());
                entity.setScrType(targetScrType);
                entity.setScrAirport(parsed.getAirport());
                entity.setStatus("RECEIPTED");
                entity.setScrActionType(line.getActionType());
                entity.setFirstFltNo(line.getFirstFltNo());
                entity.setFirstFltType(line.getFirstFltType());
                entity.setSecondFltNo(line.getSecondFltNo());
                entity.setSecondFltType(line.getSecondFltType());
                entity.setStartDate(line.getStartDate());
                entity.setEndDate(line.getEndDate());
                entity.setFltWeekUtc(line.getFltWeek());
                entity.setSeatNum(line.getSeatNum());
                entity.setFltAcType(line.getFltAcType());
                entity.setPreAirports(line.getPreAirports());
                entity.setArrTimeUtc(line.getArrTimeUtc());
                entity.setNextAirports(line.getNextAirports());
                entity.setDepTimeUtc(line.getDepTimeUtc());
                entity.setOverDay(line.getOverDay());
                entity.setRemark(line.getRemark());
                entity.setRecordType("IMPORT");
                entity.setIsVersion("N");
                fillScrLocalAndBeijingTimes(entity);
                airportScrMapper.insert(entity);
            }
            recordScrLog(tenantId, parsed.getSeason(), parsed.getAirport(), "RECEIVE", "MANUAL_RECEIVE",
                    "解析入库 " + targetScrType + " 共 " + parsed.getFlightLines().size() + " 条",
                    request.getRawMessage());
        }
        return parsed;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String previewAndSendScr(FlightSeasonScrDtos.ScrSendRequest request, boolean doSend) {
        LambdaQueryWrapper<FltSeasonAirportScr> wrapper = new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, upper(request.getFlightSession()))
                .eq(FltSeasonAirportScr::getScrType, upper(request.getScrType()))
                .eq(FltSeasonAirportScr::getScrAirport, upper(request.getScrAirport()))
                .eq(FltSeasonAirportScr::getIsVersion, "N");
        if (request.getScrIds() != null && !request.getScrIds().isEmpty()) {
            wrapper.in(FltSeasonAirportScr::getId, request.getScrIds());
        }
        List<FltSeasonAirportScr> rows = airportScrMapper.selectList(wrapper);
        if (rows.isEmpty()) {
            throw new BusinessException(400, "未找到可生成报文的时刻记录");
        }
        String text = ssimScrGenerator.generateMessage(
                request.getScrType(), request.getFlightSession(), request.getScrAirport(), rows);
        if (doSend) {
            LocalDateTime now = LocalDateTime.now();
            for (FltSeasonAirportScr r : rows) {
                r.setStatus("SENT");
                r.setLastSendTime(now);
                airportScrMapper.updateById(r);
            }
            recordScrLog(ServiceIdentityContext.requireTenantId(), upper(request.getFlightSession()),
                    upper(request.getScrAirport()), "SEND", "FLIGHT_TIME_APPLY",
                    "发送 " + upper(request.getScrType()) + " 报文共 " + rows.size() + " 条", text);
        }
        return text;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltSeasonAirportScrVersion confirmVersion(String flightSession, String scrType, String remark) {
        String session = upper(flightSession);
        String type = upper(scrType);
        List<FltSeasonAirportScr> opRows = airportScrMapper.selectList(new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, session)
                .eq(FltSeasonAirportScr::getScrType, type)
                .eq(FltSeasonAirportScr::getIsVersion, "N"));
        if (opRows.isEmpty()) {
            throw new BusinessException(400, "当前操作态无记录可确认版本");
        }
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LocalDateTime now = LocalDateTime.now();
        String verNo = session + type + VER_TIME_FMT.format(now);
        while (scrVersionMapper.selectCount(new LambdaQueryWrapper<FltSeasonAirportScrVersion>()
                .eq(FltSeasonAirportScrVersion::getVersionNo, verNo)) > 0) {
            now = now.plusMinutes(1);
            verNo = session + type + VER_TIME_FMT.format(now);
        }

        FltSeasonAirportScrVersion ver = new FltSeasonAirportScrVersion();
        ver.setTenantId(tenantId);
        ver.setFlightSession(session);
        ver.setScrType(type);
        ver.setVersionNo(verNo);
        ver.setRecordCount(opRows.size());
        ver.setRemark(remark);
        scrVersionMapper.insert(ver);

        for (FltSeasonAirportScr op : opRows) {
            FltSeasonAirportScr snap = new FltSeasonAirportScr();
            BeanUtils.copyProperties(op, snap);
            snap.setId(null);
            snap.setIsVersion("Y");
            snap.setVersionId(ver.getId());
            snap.setVersionNo(verNo);
            airportScrMapper.insert(snap);
        }
        return ver;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int importVersion(Long versionId) {
        FltSeasonAirportScrVersion ver = scrVersionMapper.selectById(versionId);
        if (ver == null) {
            throw new BusinessException(404, "历史快照版本不存在");
        }
        airportScrMapper.delete(new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, ver.getFlightSession())
                .eq(FltSeasonAirportScr::getScrType, ver.getScrType())
                .eq(FltSeasonAirportScr::getIsVersion, "N"));
        List<FltSeasonAirportScr> snaps = airportScrMapper.selectList(new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getVersionId, versionId)
                .eq(FltSeasonAirportScr::getIsVersion, "Y"));
        for (FltSeasonAirportScr snap : snaps) {
            FltSeasonAirportScr op = new FltSeasonAirportScr();
            BeanUtils.copyProperties(snap, op);
            op.setId(null);
            op.setIsVersion("N");
            op.setVersionId(null);
            op.setVersionNo(null);
            op.setStatus("UNSENT");
            airportScrMapper.insert(op);
        }
        return snaps.size();
    }

    /** {@inheritDoc} */
    @Override
    public List<FltSeasonAirportScrVersion> listVersions(String flightSession, String scrType) {
        LambdaQueryWrapper<FltSeasonAirportScrVersion> wrapper = new LambdaQueryWrapper<FltSeasonAirportScrVersion>()
                .orderByDesc(FltSeasonAirportScrVersion::getId);
        if (StringUtils.hasText(flightSession)) {
            wrapper.eq(FltSeasonAirportScrVersion::getFlightSession, upper(flightSession));
        }
        if (StringUtils.hasText(scrType)) {
            wrapper.eq(FltSeasonAirportScrVersion::getScrType, upper(scrType));
        }
        return scrVersionMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<FlightSeasonScrDtos.AirportScrVO> splitByFlightNo(Long scrId) {
        FltSeasonAirportScr src = airportScrMapper.selectById(scrId);
        if (src == null) {
            throw new BusinessException(404, "SCR 记录不存在");
        }
        if (!StringUtils.hasText(src.getFirstFltNo()) || !StringUtils.hasText(src.getSecondFltNo())) {
            throw new BusinessException(400, "仅进出港连飞记录支持按航班号拆分");
        }
        FltSeasonAirportScr arrOnly = new FltSeasonAirportScr();
        BeanUtils.copyProperties(src, arrOnly);
        arrOnly.setId(null);
        arrOnly.setSecondFltNo(null);
        arrOnly.setNextAirports(null);
        arrOnly.setDepTimeUtc(null);
        arrOnly.setDepTimeLc(null);
        arrOnly.setDepTimeBj(null);
        arrOnly.setOverDay(0);

        FltSeasonAirportScr depOnly = new FltSeasonAirportScr();
        BeanUtils.copyProperties(src, depOnly);
        depOnly.setId(null);
        depOnly.setFirstFltNo(null);
        depOnly.setPreAirports(null);
        depOnly.setArrTimeUtc(null);
        depOnly.setArrTimeLc(null);
        depOnly.setArrTimeBj(null);
        int overDay = src.getOverDay() != null ? src.getOverDay() : 0;
        if (overDay > 0) {
            depOnly.setFltWeekUtc(shiftFltWeek(src.getFltWeekUtc(), overDay));
        }
        depOnly.setOverDay(0);
        fillScrLocalAndBeijingTimes(depOnly);

        airportScrMapper.deleteById(src.getId());
        airportScrMapper.insert(arrOnly);
        airportScrMapper.insert(depOnly);
        return List.of(toScrVO(arrOnly, Map.of()), toScrVO(depOnly, Map.of()));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<FlightSeasonScrDtos.AirportScrVO> splitByWeek(FlightSeasonScrDtos.ScrSplitWeekRequest request) {
        FltSeasonAirportScr src = airportScrMapper.selectById(request.getScrId());
        if (src == null) {
            throw new BusinessException(404, "SCR 记录不存在");
        }
        List<FlightSeasonScrDtos.AirportScrVO> created = new ArrayList<>();
        airportScrMapper.deleteById(src.getId());
        for (String targetWeek : request.getTargetWeeks()) {
            FltSeasonAirportScr copy = new FltSeasonAirportScr();
            BeanUtils.copyProperties(src, copy);
            copy.setId(null);
            copy.setFltWeekUtc(targetWeek.trim());
            fillScrLocalAndBeijingTimes(copy);
            airportScrMapper.insert(copy);
            created.add(toScrVO(copy, Map.of()));
        }
        return created;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int salGenerateSrd(String flightSession) {
        return copyScrStage(upper(flightSession), "SAL", "SRD", "FROM_SAL", null, 0);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int srdGenerateHdb(String flightSession, BigDecimal minActionRate) {
        BigDecimal threshold = minActionRate != null ? minActionRate : new BigDecimal("80.00");
        return copyScrStage(upper(flightSession), "SRD", "HDB", "FROM_SRD", threshold, 0);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int hdbGenerateNextShl(String flightSession) {
        String cur = upper(flightSession);
        int year = Integer.parseInt(cur.substring(1));
        String nextSession = cur.substring(0, 1) + String.format("%02d", (year + 1) % 100);
        List<FltSeasonAirportScr> sources = airportScrMapper.selectList(new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, cur)
                .eq(FltSeasonAirportScr::getScrType, "HDB")
                .eq(FltSeasonAirportScr::getIsVersion, "N"));
        int count = 0;
        for (FltSeasonAirportScr src : sources) {
            FltSeasonAirportScr copy = new FltSeasonAirportScr();
            BeanUtils.copyProperties(src, copy);
            copy.setId(null);
            copy.setFlightSession(nextSession);
            copy.setScrType("SHL");
            copy.setRecordType("FROM_HDB");
            copy.setStartDate(src.getStartDate().plusYears(1));
            copy.setEndDate(src.getEndDate().plusYears(1));
            copy.setStatus("UNSENT");
            copy.setVersionId(null);
            copy.setVersionNo(null);
            airportScrMapper.insert(copy);
            count++;
        }
        return count;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int autoGenerateKpl(String flightSession) {
        String session = upper(flightSession);
        airportScrMapper.delete(new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, session)
                .eq(FltSeasonAirportScr::getScrType, "KPL")
                .eq(FltSeasonAirportScr::getIsVersion, "N"));
        return copyScrStage(session, "SAL", "KPL", "FROM_SAL", null, 0);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int autoGenerateHdb(String flightSession) {
        String session = upper(flightSession);
        // 优先取最新确认 SAL 版本，否则回退操作态 SAL
        FltSeasonAirportScrVersion latestSalVer = scrVersionMapper.selectOne(
                new LambdaQueryWrapper<FltSeasonAirportScrVersion>()
                        .eq(FltSeasonAirportScrVersion::getFlightSession, session)
                        .eq(FltSeasonAirportScrVersion::getScrType, "SAL")
                        .orderByDesc(FltSeasonAirportScrVersion::getId)
                        .last("LIMIT 1"));
        List<FltSeasonAirportScr> sourceRows;
        if (latestSalVer != null) {
            sourceRows = airportScrMapper.selectList(new LambdaQueryWrapper<FltSeasonAirportScr>()
                    .eq(FltSeasonAirportScr::getVersionId, latestSalVer.getId())
                    .eq(FltSeasonAirportScr::getIsVersion, "Y"));
        } else {
            sourceRows = airportScrMapper.selectList(new LambdaQueryWrapper<FltSeasonAirportScr>()
                    .eq(FltSeasonAirportScr::getFlightSession, session)
                    .eq(FltSeasonAirportScr::getScrType, "SAL")
                    .eq(FltSeasonAirportScr::getIsVersion, "N"));
        }
        int count = 0;
        for (FltSeasonAirportScr src : sourceRows) {
            FltSeasonAirportScr copy = new FltSeasonAirportScr();
            BeanUtils.copyProperties(src, copy);
            copy.setId(null);
            copy.setScrType("HDB");
            copy.setIsVersion("N");
            copy.setVersionId(null);
            copy.setVersionNo(null);
            copy.setRecordType("FROM_SAL");
            airportScrMapper.insert(copy);
            count++;
        }
        return count;
    }

    /** {@inheritDoc} */
    @Override
    public List<FltScrLog> listScrLogs(String seasonCode, String applyAirport) {
        LambdaQueryWrapper<FltScrLog> wrapper = new LambdaQueryWrapper<FltScrLog>()
                .orderByDesc(FltScrLog::getCreateTime, FltScrLog::getId);
        if (StringUtils.hasText(seasonCode)) {
            wrapper.eq(FltScrLog::getSeasonCode, upper(seasonCode));
        }
        if (StringUtils.hasText(applyAirport)) {
            wrapper.eq(FltScrLog::getApplyAirport, upper(applyAirport));
        }
        return scrLogMapper.selectList(wrapper);
    }

    /** 按过夜天数循环右移周班期（如 "135" +1天 -> "246"，周7 +1天 -> 周1） */
    static String shiftFltWeek(String week, int shiftDays) {
        if (!StringUtils.hasText(week) || shiftDays == 0) {
            return week;
        }
        boolean[] active = new boolean[8];
        for (char c : week.toCharArray()) {
            if (c >= '1' && c <= '7') {
                int d = (c - '1' + shiftDays) % 7;
                if (d < 0) {
                    d += 7;
                }
                active[d + 1] = true;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 7; i++) {
            if (active[i]) {
                sb.append(i);
            }
        }
        return sb.toString();
    }

    private int copyScrStage(String session, String fromType, String toType, String recordType,
                             BigDecimal minActionRate, int addYears) {
        List<FltSeasonAirportScr> sources = airportScrMapper.selectList(new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, session)
                .eq(FltSeasonAirportScr::getScrType, fromType)
                .eq(FltSeasonAirportScr::getIsVersion, "N"));
        int count = 0;
        for (FltSeasonAirportScr src : sources) {
            if (minActionRate != null) {
                BigDecimal rate = src.getActionRate() != null ? src.getActionRate() : BigDecimal.ZERO;
                if (rate.compareTo(minActionRate) < 0) {
                    continue;
                }
            }
            FltSeasonAirportScr copy = new FltSeasonAirportScr();
            BeanUtils.copyProperties(src, copy);
            copy.setId(null);
            copy.setScrType(toType);
            copy.setRecordType(recordType);
            copy.setStatus("UNSENT");
            copy.setIsVersion("N");
            copy.setVersionId(null);
            copy.setVersionNo(null);
            if (addYears > 0) {
                copy.setStartDate(src.getStartDate().plusYears(addYears));
                copy.setEndDate(src.getEndDate().plusYears(addYears));
            }
            airportScrMapper.insert(copy);
            count++;
        }
        return count;
    }

    private Map<String, FltSeasonAirportScr> loadLatestShlIndex(String session, String airport) {
        FltSeasonAirportScrVersion latestShl = scrVersionMapper.selectOne(
                new LambdaQueryWrapper<FltSeasonAirportScrVersion>()
                        .eq(FltSeasonAirportScrVersion::getFlightSession, session)
                        .eq(FltSeasonAirportScrVersion::getScrType, "SHL")
                        .orderByDesc(FltSeasonAirportScrVersion::getId)
                        .last("LIMIT 1"));
        LambdaQueryWrapper<FltSeasonAirportScr> q = new LambdaQueryWrapper<FltSeasonAirportScr>()
                .eq(FltSeasonAirportScr::getFlightSession, session)
                .eq(FltSeasonAirportScr::getScrType, "SHL");
        if (latestShl != null) {
            q.eq(FltSeasonAirportScr::getIsVersion, "Y").eq(FltSeasonAirportScr::getVersionId, latestShl.getId());
        } else {
            q.eq(FltSeasonAirportScr::getIsVersion, "N");
        }
        if (StringUtils.hasText(airport)) {
            q.eq(FltSeasonAirportScr::getScrAirport, upper(airport));
        }
        Map<String, FltSeasonAirportScr> map = new HashMap<>();
        for (FltSeasonAirportScr shl : airportScrMapper.selectList(q)) {
            map.putIfAbsent(scrMatchKey(shl), shl);
        }
        return map;
    }

    private String scrMatchKey(FltSeasonAirportScr r) {
        return r.getScrAirport() + "|" + Objects.toString(r.getFirstFltNo(), "")
                + "|" + Objects.toString(r.getSecondFltNo(), "")
                + "|" + Objects.toString(r.getFltWeekUtc(), "");
    }

    private FlightSeasonScrDtos.AirportScrVO toScrVO(FltSeasonAirportScr r, Map<String, FltSeasonAirportScr> shlIdx) {
        boolean diff = false;
        List<String> diffFields = new ArrayList<>();
        if ("SAL".equals(r.getScrType()) && !shlIdx.isEmpty()) {
            FltSeasonAirportScr shl = shlIdx.get(scrMatchKey(r));
            if (shl == null) {
                diff = true;
                diffFields.add("NEW_IN_SAL");
            } else {
                if (!Objects.equals(r.getArrTimeUtc(), shl.getArrTimeUtc())) {
                    diffFields.add("arrTimeUtc");
                }
                if (!Objects.equals(r.getDepTimeUtc(), shl.getDepTimeUtc())) {
                    diffFields.add("depTimeUtc");
                }
                if (!Objects.equals(r.getFltAcType(), shl.getFltAcType())) {
                    diffFields.add("fltAcType");
                }
                if (!Objects.equals(r.getPreAirports(), shl.getPreAirports())) {
                    diffFields.add("preAirports");
                }
                if (!Objects.equals(r.getNextAirports(), shl.getNextAirports())) {
                    diffFields.add("nextAirports");
                }
                if (!Objects.equals(r.getOverDay(), shl.getOverDay())) {
                    diffFields.add("overDay");
                }
                diff = !diffFields.isEmpty();
            }
        }
        return new FlightSeasonScrDtos.AirportScrVO(
                r.getId(), r.getFlightSession(), r.getScrType(), r.getScrAirport(), r.getStatus(),
                r.getScrActionType(), r.getFirstFltNo(), r.getFirstFltType(),
                r.getSecondFltNo(), r.getSecondFltType(), r.getStartDate(), r.getEndDate(),
                r.getFltWeekUtc(), r.getFltWeekBj(), r.getFltWeekLc(), r.getSeatNum(), r.getFltAcType(),
                r.getPreAirports(), r.getArrTimeUtc(), r.getArrTimeLc(), r.getArrTimeBj(),
                r.getNextAirports(), r.getDepTimeUtc(), r.getDepTimeLc(), r.getDepTimeBj(),
                r.getOverDay(), r.getActionRate() != null ? r.getActionRate().toPlainString() : null,
                r.getRemark(), r.getLastSendInfo(), r.getIsVersion(), r.getVersionNo(),
                diff, String.join(",", diffFields));
    }

    private void fillScrLocalAndBeijingTimes(FltSeasonAirportScr entity) {
        LocalDate ref = entity.getStartDate() != null ? entity.getStartDate() : LocalDate.of(2026, 11, 1);
        entity.setFltWeekBj(entity.getFltWeekUtc());
        entity.setFltWeekLc(entity.getFltWeekUtc());
        if (entity.getArrTimeUtc() != null) {
            LocalDateTime utcDt = LocalDateTime.of(ref, entity.getArrTimeUtc());
            LocalDateTime bjDt = utcDt.plusHours(8);
            entity.setArrTimeBj(bjDt.toLocalTime());
            if (!bjDt.toLocalDate().equals(ref)) {
                entity.setFltWeekBj(shiftFltWeek(entity.getFltWeekUtc(), 1));
            }
            if (timeZoneService != null) {
                LocalDateTime lcDt = timeZoneService.utcToLc(entity.getScrAirport(), utcDt);
                entity.setArrTimeLc(lcDt.toLocalTime());
                int dayDiff = (int) (lcDt.toLocalDate().toEpochDay() - ref.toEpochDay());
                if (dayDiff != 0) {
                    entity.setFltWeekLc(shiftFltWeek(entity.getFltWeekUtc(), dayDiff));
                }
            } else {
                entity.setArrTimeLc(entity.getArrTimeUtc());
            }
        }
        if (entity.getDepTimeUtc() != null) {
            LocalDateTime utcDt = LocalDateTime.of(ref, entity.getDepTimeUtc());
            entity.setDepTimeBj(utcDt.plusHours(8).toLocalTime());
            entity.setDepTimeLc(timeZoneService != null
                    ? timeZoneService.utcToLc(entity.getScrAirport(), utcDt).toLocalTime()
                    : entity.getDepTimeUtc());
        }
    }

    private int createSeasonIfAbsent(Long tenantId, String type, int year, LocalDate start, LocalDate end) {
        String session = type + String.format("%02d", year % 100);
        Long cnt = seasonMapper.selectCount(new LambdaQueryWrapper<FltSeason>()
                .eq(FltSeason::getSeasonSession, session));
        if (cnt != null && cnt > 0) {
            return 0;
        }
        FltSeason season = new FltSeason();
        season.setTenantId(tenantId);
        season.setSeaType(type);
        season.setSeaYear(year);
        season.setSeasonSession(session);
        season.setStartDate(start);
        season.setEndDate(end);
        season.setRemarks(year + ("S".equals(type) ? "夏秋航季" : "冬春航季") + "（自动生成）");
        seasonMapper.insert(season);
        return 1;
    }

    private void recordScrLog(Long tenantId, String season, String airport, String action,
                              String from, String keyInfo, String paperInfo) {
        FltScrLog row = new FltScrLog();
        row.setTenantId(tenantId);
        row.setSeasonCode(season);
        row.setApplyAirport(airport);
        row.setAction(action);
        row.setActionFrom(from);
        row.setKeyInfo(keyInfo);
        row.setPaperInfo(paperInfo);
        scrLogMapper.insert(row);
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
