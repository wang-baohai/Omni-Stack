package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltAircraftPayloadTemplate;
import com.omni.flight.entity.FltAirport;
import com.omni.flight.entity.FltDynamicChangeLog;
import com.omni.flight.entity.FltDynamicFlight;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltRfsRoute;
import com.omni.flight.entity.FltTransitConnectRule;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltAirportMapper;
import com.omni.flight.mapper.FltDynamicChangeLogMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltRfsRouteMapper;
import com.omni.flight.mapper.FltTransitConnectRuleMapper;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightDynamicService;
import com.omni.flight.service.FlightTimeZoneService;
import com.omni.flight.service.support.FlightChangeDiffSupport;
import com.omni.flight.service.support.FlightStatusPriority;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * SSOT 航班动态与多段物理/逻辑航段服务实现。
 * <p>
 * 升级要点（WP-01 以新换旧）：
 * <ul>
 *   <li>基于 {@link FlightTimeZoneService} 统一将当地起降时刻转换为 UTC 进行先后校验，彻底修复跨国际日期变更线误拦缺陷；</li>
 *   <li>支持整航班多段物理航段保存，按 C(n,2) 自动展开经停逻辑直售航段（规避原系统反向过滤与逻辑段污染缺陷）；</li>
 *   <li>8 态状态机 + 人工锁 + 字段级 JSON diff 日志（{@code flt_dynamic_change_log}）+ 携带 {@code changeCodes} 的 Outbox 事件。</li>
 * </ul>
 * </p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightDynamicServiceImpl implements FlightDynamicService {

    /** 航班动态变更 Outbox 绑定名 */
    public static final String FLIGHT_DOMAIN_BINDING = "flight-domain-out-0";

    /** 航班动态变更事件类型 */
    public static final String EVENT_FLIGHT_DYNAMIC_CHANGED = "flight.dynamic.changed.v1";

    private final FltDynamicLegMapper dynamicLegMapper;
    private final FltDynamicFlightMapper dynamicFlightMapper;
    private final FltDynamicChangeLogMapper changeLogMapper;
    private final FltAirportMapper airportMapper;
    private final FltRfsRouteMapper rfsRouteMapper;
    private final FltTransitConnectRuleMapper transitRuleMapper;
    private final FltAircraftPayloadTemplateMapper payloadTemplateMapper;
    private final FlightAirportService airportService;
    private final FlightTimeZoneService timeZoneService;
    private final ReliableMessageRelay reliableMessageRelay;

    /** {@inheritDoc} */
    @Override
    public PageResult<FlightDtos.DynamicLegVO> pageDynamicLegs(int pageNum, int pageSize,
                                                               LocalDate startDate, LocalDate endDate,
                                                               String carrierCode, String flightNo,
                                                               String depAirportCode, String arrAirportCode,
                                                               String flightStatus) {
        return pageDynamicLegsAdvanced(pageNum, pageSize, startDate, endDate, carrierCode, flightNo,
                depAirportCode, arrAirportCode, flightStatus, null, null, null, null, null);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<FlightDtos.DynamicLegVO> pageDynamicLegsAdvanced(int pageNum, int pageSize,
                                                                       LocalDate startDate, LocalDate endDate,
                                                                       String carrierCode, String flightNo,
                                                                       String depAirportCode, String arrAirportCode,
                                                                       String flightStatus, String ei,
                                                                       String legType, String bodyType,
                                                                       String flightCategory,
                                                                       List<String> carrierFlightNos) {
        LambdaQueryWrapper<FltDynamicLeg> wrapper = new LambdaQueryWrapper<FltDynamicLeg>()
                .orderByAsc(FltDynamicLeg::getFlightDate, FltDynamicLeg::getPlanDepTimeLc);
        String eiNorm = StringUtils.hasText(ei) ? upper(ei) : "";
        if ("E".equals(eiNorm)) {
            if (startDate != null) {
                wrapper.ge(FltDynamicLeg::getDepFlightDateLc, startDate);
            }
            if (endDate != null) {
                wrapper.le(FltDynamicLeg::getDepFlightDateLc, endDate);
            }
        } else if ("I".equals(eiNorm)) {
            if (startDate != null) {
                wrapper.ge(FltDynamicLeg::getArrFlightDateLc, startDate);
            }
            if (endDate != null) {
                wrapper.le(FltDynamicLeg::getArrFlightDateLc, endDate);
            }
        } else {
            if (startDate != null) {
                wrapper.ge(FltDynamicLeg::getFlightDate, startDate);
            }
            if (endDate != null) {
                wrapper.le(FltDynamicLeg::getFlightDate, endDate);
            }
        }
        if (StringUtils.hasText(carrierCode)) {
            wrapper.eq(FltDynamicLeg::getCarrierCode, upper(carrierCode));
        }
        if (StringUtils.hasText(flightNo)) {
            wrapper.like(FltDynamicLeg::getFlightNo, flightNo.trim());
        }
        if (StringUtils.hasText(depAirportCode)) {
            wrapper.eq(FltDynamicLeg::getDepAirportCode, upper(depAirportCode));
        }
        if (StringUtils.hasText(arrAirportCode)) {
            wrapper.eq(FltDynamicLeg::getArrAirportCode, upper(arrAirportCode));
        }
        if (StringUtils.hasText(flightStatus)) {
            wrapper.eq(FltDynamicLeg::getFlightStatus, upper(flightStatus));
        }
        if (StringUtils.hasText(legType)) {
            wrapper.eq(FltDynamicLeg::getLegType, upper(legType));
        }
        if (StringUtils.hasText(bodyType)) {
            wrapper.eq(FltDynamicLeg::getBodyType, upper(bodyType));
        }
        if (StringUtils.hasText(flightCategory)) {
            wrapper.eq(FltDynamicLeg::getFlightCategory, upper(flightCategory));
        }
        if (carrierFlightNos != null && !carrierFlightNos.isEmpty()) {
            List<String> validPairs = carrierFlightNos.stream()
                    .filter(StringUtils::hasText)
                    .map(s -> s.trim().toUpperCase(Locale.ROOT))
                    .filter(s -> s.length() >= 3)
                    .distinct()
                    .toList();
            if (!validPairs.isEmpty()) {
                wrapper.and(w -> {
                    for (int i = 0; i < validPairs.size(); i++) {
                        String pair = validPairs.get(i);
                        String cc = pair.substring(0, 2);
                        String fn = pair.substring(2);
                        if (i > 0) {
                            w.or();
                        }
                        w.nested(n -> n.eq(FltDynamicLeg::getCarrierCode, cc).eq(FltDynamicLeg::getFlightNo, fn));
                    }
                });
            }
        }

        Page<FltDynamicLeg> page = dynamicLegMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<FlightDtos.DynamicLegVO> records = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(records, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.DynamicLegVO getById(Long legId) {
        FltDynamicLeg leg = dynamicLegMapper.selectById(legId);
        if (leg == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }
        return toVO(leg);
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.DynamicLegVO getByKey(String carrierCode, String flightNo, LocalDate flightDate,
                                            String depAirportCode, String arrAirportCode) {
        FltDynamicLeg leg = dynamicLegMapper.selectOne(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getCarrierCode, upper(carrierCode))
                .eq(FltDynamicLeg::getFlightNo, flightNo.trim())
                .eq(FltDynamicLeg::getFlightDate, flightDate)
                .eq(FltDynamicLeg::getDepAirportCode, upper(depAirportCode))
                .eq(FltDynamicLeg::getArrAirportCode, upper(arrAirportCode))
                .last("LIMIT 1"));
        return leg != null ? toVO(leg) : null;
    }

    /** {@inheritDoc} */
    @Override
    public List<FlightDtos.DynamicLegVO> listByDateRange(LocalDate startDate, LocalDate endDate,
                                                         String depAirportCode, String arrAirportCode,
                                                         boolean excludeCancel) {
        LambdaQueryWrapper<FltDynamicLeg> wrapper = new LambdaQueryWrapper<FltDynamicLeg>()
                .ge(startDate != null, FltDynamicLeg::getFlightDate, startDate)
                .le(endDate != null, FltDynamicLeg::getFlightDate, endDate)
                .eq(StringUtils.hasText(depAirportCode), FltDynamicLeg::getDepAirportCode,
                        StringUtils.hasText(depAirportCode) ? upper(depAirportCode) : null)
                .eq(StringUtils.hasText(arrAirportCode), FltDynamicLeg::getArrAirportCode,
                        StringUtils.hasText(arrAirportCode) ? upper(arrAirportCode) : null)
                .ne(excludeCancel, FltDynamicLeg::getFlightStatus, "CANCEL")
                .orderByAsc(FltDynamicLeg::getFlightDate, FltDynamicLeg::getPlanDepTimeLc);
        return dynamicLegMapper.selectList(wrapper).stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<FlightDtos.DynamicLegVO> listActiveRfsLegs(String depAirportCode, String arrAirportCode,
                                                           LocalDateTime earliestDepTime,
                                                           LocalDateTime latestDepTime) {
        LambdaQueryWrapper<FltDynamicLeg> wrapper = new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getActype, "RFS")
                .eq(FltDynamicLeg::getDepAirportCode, upper(depAirportCode))
                .eq(FltDynamicLeg::getArrAirportCode, upper(arrAirportCode))
                .in(FltDynamicLeg::getFlightStatus, List.of("NORMAL", "DELAYED"))
                .ge(earliestDepTime != null, FltDynamicLeg::getPlanDepTimeLc, earliestDepTime)
                .le(latestDepTime != null, FltDynamicLeg::getPlanDepTimeLc, latestDepTime)
                .orderByAsc(FltDynamicLeg::getPlanDepTimeLc);
        return dynamicLegMapper.selectList(wrapper).stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightDtos.DynamicLegVO createDynamicLeg(FlightDtos.DynamicLegSaveRequest request) {
        String carrier = upper(request.getCarrierCode());
        String flightNo = request.getFlightNo().trim();
        String dep = upper(request.getDepAirportCode());
        String arr = upper(request.getArrAirportCode());
        validateScheduleTimes(dep, arr, request.getPlanDepTimeLc(), request.getPlanArrTimeLc());

        Long dup = dynamicLegMapper.selectCount(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getCarrierCode, carrier)
                .eq(FltDynamicLeg::getFlightNo, flightNo)
                .eq(FltDynamicLeg::getFlightDate, request.getFlightDate())
                .eq(FltDynamicLeg::getDepAirportCode, dep)
                .eq(FltDynamicLeg::getArrAirportCode, arr));
        if (dup != null && dup > 0) {
            throw new BusinessException(409, "航班动态航段已存在: " + carrier + flightNo + " " + dep + "-" + arr);
        }

        Long tenantId = ServiceIdentityContext.requireTenantId();
        FltDynamicLeg entity = new FltDynamicLeg();
        entity.setTenantId(tenantId);
        applyFields(entity, request, carrier, flightNo, dep, arr);
        enrichUtcAndTimeZones(entity);
        entity.setFlightId(ensureMainFlightId(tenantId, entity));
        dynamicLegMapper.insert(entity);

        FlightChangeDiffSupport.DiffResult diff = FlightChangeDiffSupport.compare(null, entity);
        recordChangeLog(entity, diff);
        publishDynamicChangedEvent(entity, diff);
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSsotDtos.DynamicFlightDetailVO upsertFlightWithLegs(FlightSsotDtos.DynamicFlightUpsertRequest request) {
        List<FlightSsotDtos.DynamicFlightLegInput> physicalInputs = request.getPhysicalLegs();
        if (physicalInputs == null || physicalInputs.isEmpty()) {
            throw new BusinessException(400, "整航班至少需要一个物理航段");
        }
        String carrier = upper(request.getCarrierCode());
        String flightNo = request.getFlightNo().trim();
        LocalDate flightDate = request.getFlightDate();

        // 校验物理航段连续性与起降时刻（UTC 口径）
        for (int i = 0; i < physicalInputs.size(); i++) {
            FlightSsotDtos.DynamicFlightLegInput leg = physicalInputs.get(i);
            String dep = upper(leg.getDepAirportCode());
            String arr = upper(leg.getArrAirportCode());
            if (dep.equals(arr)) {
                throw new BusinessException(400, "第 " + (i + 1) + " 航段起降站不能相同: " + dep);
            }
            validateScheduleTimes(dep, arr, leg.getPlanDepTimeLc(), leg.getPlanArrTimeLc());
            if (i > 0) {
                FlightSsotDtos.DynamicFlightLegInput prev = physicalInputs.get(i - 1);
                String prevArr = upper(prev.getArrAirportCode());
                if (!prevArr.equals(dep)) {
                    throw new BusinessException(400, "经停航段不连续: " + prevArr + " != " + dep);
                }
                Instant prevArrUtc = timeZoneService.lcToInstant(prevArr, prev.getPlanArrTimeLc());
                Instant currDepUtc = timeZoneService.lcToInstant(dep, leg.getPlanDepTimeLc());
                if (currDepUtc.isBefore(prevArrUtc)) {
                    throw new BusinessException(400, "第 " + (i + 1) + " 航段起飞时间早于前段到达时间");
                }
            }
        }

        Long tenantId = ServiceIdentityContext.requireTenantId();
        String ori = upper(physicalInputs.get(0).getDepAirportCode());
        String dest = upper(physicalInputs.get(physicalInputs.size() - 1).getArrAirportCode());
        StringBuilder voyageBuilder = new StringBuilder(ori);
        boolean anyInternational = false;
        List<String> statuses = new ArrayList<>();
        for (FlightSsotDtos.DynamicFlightLegInput leg : physicalInputs) {
            String dep = upper(leg.getDepAirportCode());
            String arr = upper(leg.getArrAirportCode());
            voyageBuilder.append('-').append(arr);
            if (safeIsInternational(dep, arr)) {
                anyInternational = true;
            }
            statuses.add(StringUtils.hasText(leg.getFlightStatus()) ? upper(leg.getFlightStatus()) : "NORMAL");
        }
        String voyage = voyageBuilder.toString();
        String wholeStatus = FlightStatusPriority.mergeWholeFlightStatus(statuses);
        String firstActype = upper(physicalInputs.get(0).getActype());

        // 1. Upsert SSOT 航班主表
        FltDynamicFlight mainFlight = dynamicFlightMapper.selectOne(new LambdaQueryWrapper<FltDynamicFlight>()
                .eq(FltDynamicFlight::getCarrierCode, carrier)
                .eq(FltDynamicFlight::getFlightNo, flightNo)
                .eq(FltDynamicFlight::getFlightDate, flightDate)
                .last("LIMIT 1"));
        boolean newFlight = mainFlight == null;
        if (newFlight) {
            mainFlight = new FltDynamicFlight();
            mainFlight.setTenantId(tenantId);
            mainFlight.setCarrierCode(carrier);
            mainFlight.setFlightNo(flightNo);
            mainFlight.setFlightDate(flightDate);
        }
        mainFlight.setOriAirportCode(ori);
        mainFlight.setDestAirportCode(dest);
        mainFlight.setVoyage(voyage);
        mainFlight.setActypeGroup(firstActype);
        mainFlight.setFlightType(StringUtils.hasText(request.getFlightType()) ? upper(request.getFlightType()) : "N");
        mainFlight.setLoadType(StringUtils.hasText(request.getLoadType()) ? upper(request.getLoadType()) : "P");
        mainFlight.setDi(anyInternational ? "I" : "D");
        mainFlight.setWholeStatus(wholeStatus);
        mainFlight.setIsSpa(request.getIsSpa() != null ? request.getIsSpa() : 0);
        mainFlight.setIsManualLock(request.getIsManualLock() != null ? request.getIsManualLock() : 1);
        mainFlight.setDataSource(StringUtils.hasText(request.getDataSource()) ? upper(request.getDataSource()) : "MANUAL");
        mainFlight.setLastSourceTime(LocalDateTime.now());
        mainFlight.setRemark(request.getRemark());
        if (newFlight) {
            dynamicFlightMapper.insert(mainFlight);
        } else {
            dynamicFlightMapper.updateById(mainFlight);
        }

        // 2. 构建物理航段 + C(n,2) 逻辑经停航段（避免原系统逻辑段污染，严格以物理起止索引 (i, j) 精准生成）
        int n = physicalInputs.size();
        List<FltDynamicLeg> savedLegs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            FlightSsotDtos.DynamicFlightLegInput startLeg = physicalInputs.get(i);
            for (int j = i; j < n; j++) {
                FlightSsotDtos.DynamicFlightLegInput endLeg = physicalInputs.get(j);
                boolean isPhysical = (i == j);
                String dep = upper(startLeg.getDepAirportCode());
                String arr = upper(endLeg.getArrAirportCode());
                String seqNo = (i + 1) + String.valueOf(j + 2);
                String legStatus = isPhysical
                        ? (StringUtils.hasText(startLeg.getFlightStatus()) ? upper(startLeg.getFlightStatus()) : "NORMAL")
                        : FlightStatusPriority.mergeWholeFlightStatus(statuses.subList(i, j + 1));

                FltDynamicLeg leg = upsertSingleLegFromMain(
                        tenantId, mainFlight, dep, arr, i + 1,
                        isPhysical ? "PHYSICAL" : "LOGICAL", seqNo,
                        upper(startLeg.getActype()),
                        StringUtils.hasText(startLeg.getAircraftNo()) ? upper(startLeg.getAircraftNo()) : null,
                        StringUtils.hasText(startLeg.getBodyType()) ? upper(startLeg.getBodyType()) : null,
                        startLeg.getPlanDepTimeLc(), endLeg.getPlanArrTimeLc(),
                        legStatus,
                        startLeg.getIsSharedLeg() != null ? startLeg.getIsSharedLeg() : 0,
                        startLeg.getShareFlightNos(),
                        startLeg.getDeptTerminal(), endLeg.getDestTerminal(),
                        startLeg.getRemark());
                savedLegs.add(leg);
            }
        }

        return new FlightSsotDtos.DynamicFlightDetailVO(
                mainFlight.getId(), mainFlight.getCarrierCode(), mainFlight.getFlightNo(),
                mainFlight.getFlightDate(), mainFlight.getOriAirportCode(), mainFlight.getDestAirportCode(),
                mainFlight.getVoyage(), mainFlight.getActypeGroup(), mainFlight.getFlightType(),
                mainFlight.getLoadType(), mainFlight.getDi(), mainFlight.getWholeStatus(),
                mainFlight.getIsSpa(), mainFlight.getIsManualLock(), mainFlight.getDataSource(),
                savedLegs.stream().map(this::toVO).toList());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightDtos.DynamicLegVO updateDynamicLeg(Long legId, FlightDtos.DynamicLegSaveRequest request) {
        String dep = upper(request.getDepAirportCode());
        String arr = upper(request.getArrAirportCode());
        validateScheduleTimes(dep, arr, request.getPlanDepTimeLc(), request.getPlanArrTimeLc());
        FltDynamicLeg existing = dynamicLegMapper.selectById(legId);
        if (existing == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }
        String newStatus = StringUtils.hasText(request.getFlightStatus())
                ? upper(request.getFlightStatus()) : existing.getFlightStatus();
        validateStatusTransition(existing.getFlightStatus(), newStatus);

        FltDynamicLeg beforeSnapshot = new FltDynamicLeg();
        BeanUtils.copyProperties(existing, beforeSnapshot);

        if (request.getVersion() != null) {
            existing.setVersion(request.getVersion());
        }
        String newActype = upper(request.getActype());
        boolean actypeChanged = !Objects.equals(existing.getActype(), newActype);
        applyFields(existing, request, upper(request.getCarrierCode()), request.getFlightNo().trim(), dep, arr);
        existing.setFlightStatus(newStatus);
        if (actypeChanged) {
            existing.setHasActypeChange(1);
        }
        if (request.getIsManualLock() != null) {
            existing.setIsManualLock(request.getIsManualLock());
        } else {
            // 人工修改航段默认置人工锁，防止班期或上游报文覆盖
            existing.setIsManualLock(1);
        }
        if ("DEPARTED".equals(newStatus) && existing.getRealDepTimeLc() == null) {
            existing.setRealDepTimeLc(LocalDateTime.now());
        }
        if ("ARRIVED".equals(newStatus) && existing.getRealArrTimeLc() == null) {
            existing.setRealArrTimeLc(LocalDateTime.now());
        }
        enrichUtcAndTimeZones(existing);

        int affected = dynamicLegMapper.updateById(existing);
        if (affected == 0) {
            throw new BusinessException(409, "航班动态已被并发修改，请刷新后重试");
        }
        syncMainFlightAfterLegChange(existing);

        FlightChangeDiffSupport.DiffResult diff = FlightChangeDiffSupport.compare(beforeSnapshot, existing);
        if (diff.hasChanges()) {
            recordChangeLog(existing, diff);
            if (isKeyPropChanged(diff.changeCodes())) {
                publishDynamicChangedEvent(existing, diff);
            }
        }
        return toVO(dynamicLegMapper.selectById(legId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightDtos.DynamicLegVO transitionStatus(Long legId, FlightDtos.DynamicLegStatusRequest request) {
        FltDynamicLeg existing = dynamicLegMapper.selectById(legId);
        if (existing == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }
        String targetStatus = upper(request.getFlightStatus());
        validateStatusTransition(existing.getFlightStatus(), targetStatus);

        FltDynamicLeg beforeSnapshot = new FltDynamicLeg();
        BeanUtils.copyProperties(existing, beforeSnapshot);

        if (request.getVersion() != null) {
            existing.setVersion(request.getVersion());
        }
        existing.setFlightStatus(targetStatus);
        if (request.getEstDepTimeLc() != null) {
            existing.setEstDepTimeLc(request.getEstDepTimeLc());
        }
        if (request.getEstArrTimeLc() != null) {
            existing.setEstArrTimeLc(request.getEstArrTimeLc());
        }
        if (request.getRealDepTimeLc() != null) {
            existing.setRealDepTimeLc(request.getRealDepTimeLc());
        } else if ("DEPARTED".equals(targetStatus) && existing.getRealDepTimeLc() == null) {
            existing.setRealDepTimeLc(LocalDateTime.now());
        }
        if (request.getRealArrTimeLc() != null) {
            existing.setRealArrTimeLc(request.getRealArrTimeLc());
        } else if ("ARRIVED".equals(targetStatus) && existing.getRealArrTimeLc() == null) {
            existing.setRealArrTimeLc(LocalDateTime.now());
        }
        if (request.getDelayReasonCode() != null) {
            existing.setDelayReasonCode(request.getDelayReasonCode());
        }
        if (request.getDelayReason() != null) {
            existing.setDelayReason(request.getDelayReason());
        }
        if (request.getCancelReason() != null) {
            existing.setCancelReason(request.getCancelReason());
        }
        if (request.getRemark() != null) {
            existing.setRemark(request.getRemark());
        }
        enrichUtcAndTimeZones(existing);

        int affected = dynamicLegMapper.updateById(existing);
        if (affected == 0) {
            throw new BusinessException(409, "航班动态状态更新发生并发冲突，请刷新后重试");
        }
        syncMainFlightAfterLegChange(existing);

        FlightChangeDiffSupport.DiffResult diff = FlightChangeDiffSupport.compare(beforeSnapshot, existing);
        if (diff.hasChanges()) {
            recordChangeLog(existing, diff);
        }
        publishDynamicChangedEvent(existing, diff);
        return toVO(dynamicLegMapper.selectById(legId));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightDtos.DynamicLegVO toggleManualLock(Long legId, boolean locked) {
        FltDynamicLeg existing = dynamicLegMapper.selectById(legId);
        if (existing == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }
        existing.setIsManualLock(locked ? 1 : 0);
        dynamicLegMapper.updateById(existing);
        if (existing.getFlightId() != null && dynamicFlightMapper != null) {
            FltDynamicFlight main = dynamicFlightMapper.selectById(existing.getFlightId());
            if (main != null) {
                main.setIsManualLock(locked ? 1 : 0);
                dynamicFlightMapper.updateById(main);
            }
        }
        return toVO(existing);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDynamicLeg(Long legId) {
        FltDynamicLeg existing = dynamicLegMapper.selectById(legId);
        if (existing == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }
        if ("DEPARTED".equals(existing.getFlightStatus()) || "ARRIVED".equals(existing.getFlightStatus())) {
            throw new BusinessException(409, "已起飞或已落地航段禁止删除");
        }
        dynamicLegMapper.deleteById(legId);
    }

    /** {@inheritDoc} */
    @Override
    public List<FltDynamicChangeLog> listChangeLogs(Long legId) {
        return changeLogMapper.selectList(new LambdaQueryWrapper<FltDynamicChangeLog>()
                .eq(FltDynamicChangeLog::getDynamicLegId, legId)
                .orderByDesc(FltDynamicChangeLog::getOperateTime, FltDynamicChangeLog::getId));
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.FlightOverviewVO getOverview() {
        LocalDate today = LocalDate.now();
        long airportCount = safeCount(airportMapper.selectCount(new LambdaQueryWrapper<FltAirport>()));
        long rfsCount = safeCount(rfsRouteMapper.selectCount(new LambdaQueryWrapper<FltRfsRoute>()
                .eq(FltRfsRoute::getStatus, "NORMAL")));
        long transitCount = safeCount(transitRuleMapper.selectCount(new LambdaQueryWrapper<FltTransitConnectRule>()
                .eq(FltTransitConnectRule::getStatus, "NORMAL")));
        long todayLegs = safeCount(dynamicLegMapper.selectCount(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getFlightDate, today)
                .ne(FltDynamicLeg::getFlightStatus, "CANCEL")));
        long next14Legs = safeCount(dynamicLegMapper.selectCount(new LambdaQueryWrapper<FltDynamicLeg>()
                .ge(FltDynamicLeg::getFlightDate, today)
                .le(FltDynamicLeg::getFlightDate, today.plusDays(14))
                .ne(FltDynamicLeg::getFlightStatus, "CANCEL")));
        long tplCount = safeCount(payloadTemplateMapper.selectCount(new LambdaQueryWrapper<FltAircraftPayloadTemplate>()
                .eq(FltAircraftPayloadTemplate::getStatus, "NORMAL")));
        return new FlightDtos.FlightOverviewVO(
                airportCount, rfsCount, transitCount, todayLegs, next14Legs, tplCount);
    }

    /**
     * 供多源接入和班期生成复用的单航段 upsert 方法。
     */
    private FltDynamicLeg upsertSingleLegFromMain(Long tenantId, FltDynamicFlight main,
                                                  String dep, String arr, int serialNo,
                                                  String legType, String seqNo,
                                                  String actype, String aircraftNo, String bodyType,
                                                  LocalDateTime planDepLc, LocalDateTime planArrLc,
                                                  String status, int isSharedLeg, String shareFlightNos,
                                                  String deptTerminal, String destTerminal, String remark) {
        FltDynamicLeg existing = dynamicLegMapper.selectOne(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getCarrierCode, main.getCarrierCode())
                .eq(FltDynamicLeg::getFlightNo, main.getFlightNo())
                .eq(FltDynamicLeg::getFlightDate, main.getFlightDate())
                .eq(FltDynamicLeg::getDepAirportCode, dep)
                .eq(FltDynamicLeg::getArrAirportCode, arr)
                .last("LIMIT 1"));

        FltDynamicLeg beforeSnapshot = null;
        FltDynamicLeg target;
        if (existing != null) {
            beforeSnapshot = new FltDynamicLeg();
            BeanUtils.copyProperties(existing, beforeSnapshot);
            target = existing;
            if (!Objects.equals(existing.getActype(), actype)) {
                target.setHasActypeChange(1);
            }
        } else {
            target = new FltDynamicLeg();
            target.setTenantId(tenantId);
            target.setHasActypeChange(0);
            target.setRecCount(1);
        }

        target.setFlightId(main.getId());
        target.setCarrierCode(main.getCarrierCode());
        target.setFlightNo(main.getFlightNo());
        target.setFlightDate(main.getFlightDate());
        target.setDepAirportCode(dep);
        target.setArrAirportCode(arr);
        target.setSerialNo(serialNo);
        target.setLegType(legType);
        target.setSeqNo(seqNo);
        target.setActype(actype);
        target.setAircraftNo(aircraftNo);
        target.setBodyType(bodyType);
        target.setFlightCategory(resolveCategory(main.getCarrierCode(), actype, main.getLoadType()));
        target.setFlightStatus(status);
        target.setDi(safeIsInternational(dep, arr) ? "I" : "D");
        target.setPlanDepTimeLc(planDepLc);
        target.setPlanArrTimeLc(planArrLc);
        target.setIsSharedLeg(isSharedLeg);
        target.setIsManualLock(main.getIsManualLock());
        target.setShareFlightNos(shareFlightNos);
        target.setDeptTerminal(deptTerminal);
        target.setDestTerminal(destTerminal);
        target.setDataSource(main.getDataSource());
        target.setRemark(remark);
        enrichUtcAndTimeZones(target);

        if (existing == null) {
            dynamicLegMapper.insert(target);
        } else {
            dynamicLegMapper.updateById(target);
        }
        FlightChangeDiffSupport.DiffResult diff = FlightChangeDiffSupport.compare(beforeSnapshot, target);
        if (diff.hasChanges()) {
            recordChangeLog(target, diff);
            if ("PHYSICAL".equals(legType) || existing == null) {
                publishDynamicChangedEvent(target, diff);
            }
        }
        return target;
    }

    private Long ensureMainFlightId(Long tenantId, FltDynamicLeg leg) {
        if (dynamicFlightMapper == null) {
            return null;
        }
        FltDynamicFlight main = dynamicFlightMapper.selectOne(new LambdaQueryWrapper<FltDynamicFlight>()
                .eq(FltDynamicFlight::getCarrierCode, leg.getCarrierCode())
                .eq(FltDynamicFlight::getFlightNo, leg.getFlightNo())
                .eq(FltDynamicFlight::getFlightDate, leg.getFlightDate())
                .last("LIMIT 1"));
        if (main != null) {
            return main.getId();
        }
        main = new FltDynamicFlight();
        main.setTenantId(tenantId);
        main.setCarrierCode(leg.getCarrierCode());
        main.setFlightNo(leg.getFlightNo());
        main.setFlightDate(leg.getFlightDate());
        main.setOriAirportCode(leg.getDepAirportCode());
        main.setDestAirportCode(leg.getArrAirportCode());
        main.setVoyage(leg.getDepAirportCode() + "-" + leg.getArrAirportCode());
        main.setActypeGroup(leg.getActype());
        main.setFlightType("N");
        main.setLoadType(leg.getFlightCategory());
        main.setDi(leg.getDi());
        main.setWholeStatus(FlightStatusPriority.mergeWholeFlightStatus(List.of(leg.getFlightStatus())));
        main.setIsSpa(0);
        main.setIsManualLock(leg.getIsManualLock() != null ? leg.getIsManualLock() : 0);
        main.setDataSource(leg.getDataSource() != null ? leg.getDataSource() : "MANUAL");
        main.setLastSourceTime(LocalDateTime.now());
        dynamicFlightMapper.insert(main);
        return main.getId();
    }

    private void syncMainFlightAfterLegChange(FltDynamicLeg leg) {
        if (dynamicFlightMapper == null || leg.getFlightId() == null) {
            return;
        }
        FltDynamicFlight main = dynamicFlightMapper.selectById(leg.getFlightId());
        if (main == null) {
            return;
        }
        List<FltDynamicLeg> physicalLegs = dynamicLegMapper.selectList(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getFlightId, leg.getFlightId())
                .eq(FltDynamicLeg::getLegType, "PHYSICAL"));
        List<String> statuses = (physicalLegs == null || physicalLegs.isEmpty())
                ? List.of(leg.getFlightStatus())
                : physicalLegs.stream().map(FltDynamicLeg::getFlightStatus).toList();
        main.setWholeStatus(FlightStatusPriority.mergeWholeFlightStatus(statuses));
        if ("PHYSICAL".equals(leg.getLegType()) && leg.getSerialNo() != null && leg.getSerialNo() == 1) {
            main.setActypeGroup(leg.getActype());
        }
        if (Integer.valueOf(1).equals(leg.getIsManualLock())) {
            main.setIsManualLock(1);
        }
        dynamicFlightMapper.updateById(main);
    }

    private void recordChangeLog(FltDynamicLeg leg, FlightChangeDiffSupport.DiffResult diff) {
        if (changeLogMapper == null || diff == null || !diff.hasChanges()) {
            return;
        }
        FltDynamicChangeLog logEntity = new FltDynamicChangeLog();
        logEntity.setTenantId(leg.getTenantId() != null ? leg.getTenantId() : ServiceIdentityContext.requireTenantId());
        logEntity.setFlightId(leg.getFlightId());
        logEntity.setDynamicLegId(leg.getId());
        logEntity.setCarrierCode(leg.getCarrierCode());
        logEntity.setFlightNo(leg.getFlightNo());
        logEntity.setFlightDate(leg.getFlightDate());
        logEntity.setDepAirportCode(leg.getDepAirportCode());
        logEntity.setArrAirportCode(leg.getArrAirportCode());
        logEntity.setDi(leg.getDi());
        logEntity.setChangeCodes(String.join(",", diff.changeCodes()));
        logEntity.setDiffJson(diff.diffJson());
        logEntity.setDataSource(leg.getDataSource() != null ? leg.getDataSource() : "MANUAL");
        logEntity.setOperateBy(resolveCurrentUsername());
        logEntity.setOperateTime(LocalDateTime.now());
        changeLogMapper.insert(logEntity);
    }

    private void publishDynamicChangedEvent(FltDynamicLeg leg, FlightChangeDiffSupport.DiffResult diff) {
        Long tenantId = leg.getTenantId() != null ? leg.getTenantId() : ServiceIdentityContext.requireTenantId();
        String eventId = "flt-chg-" + leg.getId() + "-" + UUID.randomUUID();
        List<String> codes = diff != null ? diff.changeCodes() : List.of();
        String oldActype = diff != null ? diff.oldActype() : null;
        FlightDtos.FlightDynamicChangedEvent event = new FlightDtos.FlightDynamicChangedEvent(
                eventId, EVENT_FLIGHT_DYNAMIC_CHANGED, tenantId, leg.getId(),
                leg.getCarrierCode(), leg.getFlightNo(), leg.getFlightDate(),
                leg.getDepAirportCode(), leg.getArrAirportCode(), leg.getActype(),
                leg.getFlightStatus(), leg.getPlanDepTimeLc(), leg.getPlanArrTimeLc(), leg.getRealDepTimeLc(),
                codes, oldActype, leg.getLegType() != null ? leg.getLegType() : "PHYSICAL",
                leg.getPlanDepTimeUtc(), leg.getPlanArrTimeUtc());
        reliableMessageRelay.send(FLIGHT_DOMAIN_BINDING, event, tenantId, eventId);
        log.info("已写入航班动态变更 Outbox 事件: eventId={}, legId={}, status={}, changeCodes={}",
                eventId, leg.getId(), leg.getFlightStatus(), codes);
    }

    private void validateScheduleTimes(String depAirport, String arrAirport,
                                       LocalDateTime depTimeLc, LocalDateTime arrTimeLc) {
        if (depTimeLc == null || arrTimeLc == null) {
            throw new BusinessException(400, "计划起降时间不能为空");
        }
        if (timeZoneService != null) {
            Instant depUtc = timeZoneService.lcToInstant(depAirport, depTimeLc);
            Instant arrUtc = timeZoneService.lcToInstant(arrAirport, arrTimeLc);
            if (depUtc != null && arrUtc != null) {
                if (!arrUtc.isAfter(depUtc)) {
                    throw new BusinessException(400, "计划到达时间(UTC)必须晚于计划起飞时间(UTC)");
                }
                return;
            }
        }
        if (!arrTimeLc.isAfter(depTimeLc)) {
            throw new BusinessException(400, "计划到达时间必须晚于计划起飞时间");
        }
    }

    private void enrichUtcAndTimeZones(FltDynamicLeg leg) {
        if (leg.getPlanDepTimeLc() != null) {
            leg.setDepFlightDateLc(leg.getPlanDepTimeLc().toLocalDate());
        }
        if (leg.getPlanArrTimeLc() != null) {
            leg.setArrFlightDateLc(leg.getPlanArrTimeLc().toLocalDate());
        }
        if (timeZoneService == null) {
            return;
        }
        String dep = leg.getDepAirportCode();
        String arr = leg.getArrAirportCode();
        leg.setPlanDepTimeUtc(timeZoneService.lcToUtc(dep, leg.getPlanDepTimeLc()));
        leg.setPlanArrTimeUtc(timeZoneService.lcToUtc(arr, leg.getPlanArrTimeLc()));
        leg.setEstDepTimeUtc(timeZoneService.lcToUtc(dep, leg.getEstDepTimeLc()));
        leg.setEstArrTimeUtc(timeZoneService.lcToUtc(arr, leg.getEstArrTimeLc()));
        leg.setRealDepTimeUtc(timeZoneService.lcToUtc(dep, leg.getRealDepTimeLc()));
        leg.setRealArrTimeUtc(timeZoneService.lcToUtc(arr, leg.getRealArrTimeLc()));
        leg.setDepTimeZone(timeZoneService.resolveOffsetString(dep, leg.getPlanDepTimeLc()));
        leg.setArrTimeZone(timeZoneService.resolveOffsetString(arr, leg.getPlanArrTimeLc()));
    }

    private void validateStatusTransition(String currentStatus, String targetStatus) {
        if (Objects.equals(currentStatus, targetStatus)) {
            return;
        }
        if (!FlightStatusPriority.isTransitionAllowed(currentStatus, targetStatus)) {
            if ("DEPARTED".equals(currentStatus)) {
                throw new BusinessException(409, "航班已起飞，禁止变更为 " + targetStatus);
            }
            if ("ARRIVED".equals(currentStatus)) {
                throw new BusinessException(409, "航班已落地，禁止变更为 " + targetStatus);
            }
            throw new BusinessException(409, "航班状态 " + currentStatus + " 禁止流转为 " + targetStatus);
        }
    }

    private boolean isKeyPropChanged(List<String> changeCodes) {
        return changeCodes.stream().anyMatch(c ->
                "ACTYPE_CHANGE".equals(c) || "TIME_CHANGE".equals(c)
                        || "STATUS_CHANGE".equals(c) || "CANCEL".equals(c) || "RECOVER".equals(c));
    }

    private void applyFields(FltDynamicLeg entity, FlightDtos.DynamicLegSaveRequest req,
                             String carrier, String flightNo, String dep, String arr) {
        entity.setCarrierCode(carrier);
        entity.setFlightNo(flightNo);
        entity.setFlightDate(req.getFlightDate());
        entity.setDepAirportCode(dep);
        entity.setArrAirportCode(arr);
        entity.setSerialNo(req.getSerialNo() != null ? req.getSerialNo() : 1);
        entity.setLegType(StringUtils.hasText(req.getLegType()) ? upper(req.getLegType()) : "PHYSICAL");
        entity.setSeqNo(StringUtils.hasText(req.getSeqNo()) ? req.getSeqNo().trim() : (entity.getSerialNo() + "" + (entity.getSerialNo() + 1)));
        String actype = upper(req.getActype());
        entity.setActype(actype);
        entity.setAircraftNo(StringUtils.hasText(req.getAircraftNo()) ? upper(req.getAircraftNo()) : null);
        entity.setBodyType(StringUtils.hasText(req.getBodyType()) ? upper(req.getBodyType()) : null);
        if (entity.getHasActypeChange() == null) {
            entity.setHasActypeChange(0);
        }
        entity.setFlightCategory(resolveCategory(carrier, actype, req.getFlightCategory()));
        entity.setFlightStatus(StringUtils.hasText(req.getFlightStatus()) ? upper(req.getFlightStatus()) : "NORMAL");
        if (StringUtils.hasText(req.getDi())) {
            entity.setDi(upper(req.getDi()));
        } else {
            entity.setDi(safeIsInternational(dep, arr) ? "I" : "D");
        }
        entity.setPlanDepTimeLc(req.getPlanDepTimeLc());
        entity.setPlanArrTimeLc(req.getPlanArrTimeLc());
        entity.setEstDepTimeLc(req.getEstDepTimeLc());
        entity.setEstArrTimeLc(req.getEstArrTimeLc());
        entity.setRealDepTimeLc(req.getRealDepTimeLc());
        entity.setRealArrTimeLc(req.getRealArrTimeLc());
        entity.setIsSharedLeg(req.getIsSharedLeg() != null ? req.getIsSharedLeg() : 0);
        if (req.getIsManualLock() != null) {
            entity.setIsManualLock(req.getIsManualLock());
        } else if (entity.getIsManualLock() == null) {
            entity.setIsManualLock(0);
        }
        entity.setShareFlightNos(req.getShareFlightNos());
        entity.setDeptTerminal(req.getDeptTerminal());
        entity.setDestTerminal(req.getDestTerminal());
        entity.setDelayReasonCode(req.getDelayReasonCode());
        entity.setDelayReason(req.getDelayReason());
        entity.setCancelReason(req.getCancelReason());
        entity.setDataSource(StringUtils.hasText(req.getDataSource()) ? upper(req.getDataSource()) : "MANUAL");
        if (entity.getRecCount() == null) {
            entity.setRecCount(1);
        }
        entity.setRemark(req.getRemark());
    }

    private String resolveCategory(String carrier, String actype, String explicitCategory) {
        if ("RFS".equals(actype)) {
            return StringUtils.hasText(explicitCategory) ? upper(explicitCategory) : "T";
        }
        if (StringUtils.hasText(explicitCategory)) {
            return upper(explicitCategory);
        }
        return ("CK".equals(carrier) || actype.endsWith("F")) ? "C" : "P";
    }

    private boolean safeIsInternational(String dep, String arr) {
        try {
            return airportService.isInternational(dep, arr);
        } catch (Exception ex) {
            return false;
        }
    }

    private FlightDtos.DynamicLegVO toVO(FltDynamicLeg leg) {
        return new FlightDtos.DynamicLegVO(
                leg.getId(), leg.getCarrierCode(), leg.getFlightNo(), leg.getFlightDate(),
                leg.getDepAirportCode(), leg.getArrAirportCode(), leg.getSerialNo(),
                leg.getActype(), leg.getAircraftNo(), leg.getFlightCategory(), leg.getFlightStatus(),
                leg.getDi(), leg.getPlanDepTimeLc(), leg.getPlanArrTimeLc(),
                leg.getEstDepTimeLc(), leg.getEstArrTimeLc(), leg.getRealDepTimeLc(), leg.getRealArrTimeLc(),
                leg.getIsSharedLeg(), leg.getRemark(), leg.getVersion(),
                leg.getFlightId(),
                leg.getLegType() != null ? leg.getLegType() : "PHYSICAL",
                leg.getSeqNo() != null ? leg.getSeqNo() : "12",
                leg.getDepFlightDateLc(), leg.getArrFlightDateLc(),
                leg.getPlanDepTimeUtc(), leg.getPlanArrTimeUtc(),
                leg.getDepTimeZone(), leg.getArrTimeZone(),
                leg.getBodyType(),
                leg.getHasActypeChange() != null ? leg.getHasActypeChange() : 0,
                leg.getIsManualLock() != null ? leg.getIsManualLock() : 0,
                leg.getShareFlightNos(),
                leg.getDataSource() != null ? leg.getDataSource() : "MANUAL");
    }

    private String resolveCurrentUsername() {
        try {
            return ServiceIdentityContext.require().username();
        } catch (Exception ex) {
            return "system";
        }
    }

    private String upper(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private long safeCount(Long count) {
        return count != null ? count : 0L;
    }
}
