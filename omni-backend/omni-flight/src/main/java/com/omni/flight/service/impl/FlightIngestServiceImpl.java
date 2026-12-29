package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.dto.FlightSsotDtos;
import com.omni.flight.entity.FltDynamicChangeLog;
import com.omni.flight.entity.FltDynamicFlight;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltIngestLog;
import com.omni.flight.mapper.FltDynamicChangeLogMapper;
import com.omni.flight.mapper.FltDynamicFlightMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltIngestLogMapper;
import com.omni.flight.service.FlightIngestService;
import com.omni.flight.service.FlightTimeZoneService;
import com.omni.flight.service.support.FlightChangeDiffSupport;
import com.omni.flight.service.support.FlightStatusPriority;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * 外部多源航班报文接入清洗服务实现（幂等去重、人工锁保护、D/I/R/SI/SR 归一与 Outbox 下发）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlightIngestServiceImpl implements FlightIngestService {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper().findAndRegisterModules();

    private final FltDynamicFlightMapper dynamicFlightMapper;
    private final FltDynamicLegMapper dynamicLegMapper;
    private final FltDynamicChangeLogMapper changeLogMapper;
    private final FltIngestLogMapper ingestLogMapper;
    private final FlightTimeZoneService timeZoneService;
    private final ReliableMessageRelay reliableMessageRelay;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FlightSsotDtos.IngestResultVO ingestSegment(FlightSsotDtos.StandardFlightSegmentDTO seg) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String rawJson = toJson(seg);
        String sha256 = sha256(rawJson);
        String sourceSystem = upper(seg.getSourceSystem());
        String sourceSegId = seg.getSourceSegmentId().trim();
        String carrier = upper(seg.getCarrierCode());
        String flightNo = seg.getFlightNo().trim();
        String dep = upper(seg.getDepAirportCode());
        String arr = upper(seg.getArrAirportCode());

        // 1. 报文级完全重复幂等检查
        Long dupLog = ingestLogMapper.selectCount(new LambdaQueryWrapper<FltIngestLog>()
                .eq(FltIngestLog::getSourceSegmentId, sourceSegId)
                .eq(FltIngestLog::getPayloadSha256, sha256)
                .in(FltIngestLog::getProcessStatus, List.of("CREATED", "UPDATED")));
        if (dupLog != null && dupLog > 0) {
            recordIngestLog(tenantId, sourceSystem, sourceSegId, carrier, flightNo, seg, sha256, rawJson,
                    "SKIPPED_DUP", null, "与最近已处理报文内容完全一致，幂等跳过");
            return new FlightSsotDtos.IngestResultVO(sourceSegId, "SKIPPED_DUP", null, "报文内容未变化，幂等跳过");
        }

        // 2. 按 sourceSegmentId 或自然键定位存量航段
        FltDynamicLeg existing = dynamicLegMapper.selectOne(new LambdaQueryWrapper<FltDynamicLeg>()
                .eq(FltDynamicLeg::getSourceSegmentId, sourceSegId)
                .last("LIMIT 1"));
        if (existing == null) {
            existing = dynamicLegMapper.selectOne(new LambdaQueryWrapper<FltDynamicLeg>()
                    .eq(FltDynamicLeg::getCarrierCode, carrier)
                    .eq(FltDynamicLeg::getFlightNo, flightNo)
                    .eq(FltDynamicLeg::getFlightDate, seg.getFlightDate())
                    .eq(FltDynamicLeg::getDepAirportCode, dep)
                    .eq(FltDynamicLeg::getArrAirportCode, arr)
                    .last("LIMIT 1"));
        }

        // 3. 人工锁定保护：绝不覆写航控/运力人工调度结果
        if (existing != null && Integer.valueOf(1).equals(existing.getIsManualLock())) {
            recordIngestLog(tenantId, sourceSystem, sourceSegId, carrier, flightNo, seg, sha256, rawJson,
                    "SKIPPED_LOCK", existing.getId(), "目标航段已人工锁定，拒绝上游报文覆写");
            return new FlightSsotDtos.IngestResultVO(sourceSegId, "SKIPPED_LOCK", existing.getId(),
                    "航段已人工锁定，跳过上游覆写");
        }

        String normalizedDi = normalizeRawDi(seg.getRawDi());
        String actype = upper(seg.getActype());
        String status = StringUtils.hasText(seg.getFlightStatus()) ? upper(seg.getFlightStatus()) : "NORMAL";
        String category = resolveCategory(carrier, actype, seg.getFlightCategory());

        FltDynamicLeg beforeSnapshot = null;
        FltDynamicLeg target;
        String processStatus;
        if (existing == null) {
            target = new FltDynamicLeg();
            target.setTenantId(tenantId);
            target.setHasActypeChange(0);
            target.setIsManualLock(0);
            target.setRecCount(1);
            processStatus = "CREATED";
        } else {
            beforeSnapshot = new FltDynamicLeg();
            BeanUtils.copyProperties(existing, beforeSnapshot);
            target = existing;
            if (!Objects.equals(existing.getActype(), actype)) {
                target.setHasActypeChange(1);
            }
            target.setRecCount((existing.getRecCount() != null ? existing.getRecCount() : 1) + 1);
            processStatus = "UPDATED";
        }

        target.setSourceSegmentId(sourceSegId);
        target.setCarrierCode(carrier);
        target.setFlightNo(flightNo);
        target.setFlightDate(seg.getFlightDate());
        target.setDepAirportCode(dep);
        target.setArrAirportCode(arr);
        target.setSerialNo(seg.getSerialNo() != null ? seg.getSerialNo() : 1);
        target.setLegType(StringUtils.hasText(seg.getLegType()) ? upper(seg.getLegType()) : "PHYSICAL");
        target.setSeqNo(StringUtils.hasText(seg.getSeqNo()) ? seg.getSeqNo().trim() : "12");
        target.setActype(actype);
        target.setAircraftNo(StringUtils.hasText(seg.getAircraftNo()) ? upper(seg.getAircraftNo()) : null);
        target.setBodyType(StringUtils.hasText(seg.getBodyType()) ? upper(seg.getBodyType()) : null);
        target.setFlightCategory(category);
        target.setFlightStatus(status);
        target.setDi(normalizedDi);
        target.setPlanDepTimeLc(seg.getPlanDepTimeLc());
        target.setPlanArrTimeLc(seg.getPlanArrTimeLc());
        target.setEstDepTimeLc(seg.getEstDepTimeLc());
        target.setEstArrTimeLc(seg.getEstArrTimeLc());
        target.setRealDepTimeLc(seg.getRealDepTimeLc());
        target.setRealArrTimeLc(seg.getRealArrTimeLc());
        target.setDepFlightDateLc(seg.getPlanDepTimeLc().toLocalDate());
        target.setArrFlightDateLc(seg.getPlanArrTimeLc().toLocalDate());
        if (timeZoneService != null) {
            target.setPlanDepTimeUtc(timeZoneService.lcToUtc(dep, seg.getPlanDepTimeLc()));
            target.setPlanArrTimeUtc(timeZoneService.lcToUtc(arr, seg.getPlanArrTimeLc()));
            target.setEstDepTimeUtc(timeZoneService.lcToUtc(dep, seg.getEstDepTimeLc()));
            target.setEstArrTimeUtc(timeZoneService.lcToUtc(arr, seg.getEstArrTimeLc()));
            target.setRealDepTimeUtc(timeZoneService.lcToUtc(dep, seg.getRealDepTimeLc()));
            target.setRealArrTimeUtc(timeZoneService.lcToUtc(arr, seg.getRealArrTimeLc()));
            target.setDepTimeZone(timeZoneService.resolveOffsetString(dep, seg.getPlanDepTimeLc()));
            target.setArrTimeZone(timeZoneService.resolveOffsetString(arr, seg.getPlanArrTimeLc()));
        }
        target.setIsSharedLeg(StringUtils.hasText(seg.getShareFlightNos()) ? 1 : 0);
        target.setShareFlightNos(seg.getShareFlightNos());
        target.setDeptTerminal(seg.getDeptTerminal());
        target.setDestTerminal(seg.getDestTerminal());
        target.setDelayReasonCode(seg.getDelayReasonCode());
        target.setDelayReason(seg.getDelayReason());
        target.setCancelReason(seg.getCancelReason());
        target.setDataSource(sourceSystem);
        target.setRemark(seg.getRemark());

        if (target.getFlightId() == null) {
            target.setFlightId(ensureMainFlight(tenantId, target, sourceSystem));
        }

        if (existing == null) {
            dynamicLegMapper.insert(target);
        } else {
            dynamicLegMapper.updateById(target);
        }

        FlightChangeDiffSupport.DiffResult diff = FlightChangeDiffSupport.compare(beforeSnapshot, target);
        if (diff.hasChanges()) {
            recordChangeLog(target, diff);
            publishEvent(target, diff);
        }
        recordIngestLog(tenantId, sourceSystem, sourceSegId, carrier, flightNo, seg, sha256, rawJson,
                processStatus, target.getId(), null);
        return new FlightSsotDtos.IngestResultVO(sourceSegId, processStatus, target.getId(), "清洗入库成功");
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<FlightSsotDtos.IngestResultVO> ingestBatch(List<FlightSsotDtos.StandardFlightSegmentDTO> segments) {
        List<FlightSsotDtos.IngestResultVO> results = new ArrayList<>();
        for (FlightSsotDtos.StandardFlightSegmentDTO seg : segments) {
            results.add(ingestSegment(seg));
        }
        return results;
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<FltIngestLog> pageIngestLogs(int pageNum, int pageSize, String sourceSystem, String processStatus) {
        LambdaQueryWrapper<FltIngestLog> wrapper = new LambdaQueryWrapper<FltIngestLog>()
                .orderByDesc(FltIngestLog::getReceivedTime, FltIngestLog::getId);
        if (StringUtils.hasText(sourceSystem)) {
            wrapper.eq(FltIngestLog::getSourceSystem, upper(sourceSystem));
        }
        if (StringUtils.hasText(processStatus)) {
            wrapper.eq(FltIngestLog::getProcessStatus, upper(processStatus));
        }
        Page<FltIngestLog> page = ingestLogMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return new PageResult<>(page.getRecords(), page.getTotal(), pageSize, pageNum);
    }

    /** 归一化中台 D / I / R / SI / SR 为标准 D 或 I */
    static String normalizeRawDi(String rawDi) {
        if (!StringUtils.hasText(rawDi)) {
            return "D";
        }
        String norm = rawDi.trim().toUpperCase(Locale.ROOT);
        return ("I".equals(norm) || "R".equals(norm) || "SI".equals(norm) || "SR".equals(norm)) ? "I" : "D";
    }

    private Long ensureMainFlight(Long tenantId, FltDynamicLeg leg, String sourceSystem) {
        FltDynamicFlight main = dynamicFlightMapper.selectOne(new LambdaQueryWrapper<FltDynamicFlight>()
                .eq(FltDynamicFlight::getCarrierCode, leg.getCarrierCode())
                .eq(FltDynamicFlight::getFlightNo, leg.getFlightNo())
                .eq(FltDynamicFlight::getFlightDate, leg.getFlightDate())
                .last("LIMIT 1"));
        if (main != null) {
            main.setLastSourceTime(LocalDateTime.now());
            dynamicFlightMapper.updateById(main);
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
        main.setIsManualLock(0);
        main.setDataSource(sourceSystem);
        main.setLastSourceTime(LocalDateTime.now());
        dynamicFlightMapper.insert(main);
        return main.getId();
    }

    private void recordChangeLog(FltDynamicLeg leg, FlightChangeDiffSupport.DiffResult diff) {
        if (changeLogMapper == null) {
            return;
        }
        FltDynamicChangeLog row = new FltDynamicChangeLog();
        row.setTenantId(leg.getTenantId());
        row.setFlightId(leg.getFlightId());
        row.setDynamicLegId(leg.getId());
        row.setCarrierCode(leg.getCarrierCode());
        row.setFlightNo(leg.getFlightNo());
        row.setFlightDate(leg.getFlightDate());
        row.setDepAirportCode(leg.getDepAirportCode());
        row.setArrAirportCode(leg.getArrAirportCode());
        row.setDi(leg.getDi());
        row.setChangeCodes(String.join(",", diff.changeCodes()));
        row.setDiffJson(diff.diffJson());
        row.setDataSource(leg.getDataSource());
        row.setOperateBy("ingest:" + leg.getDataSource());
        row.setOperateTime(LocalDateTime.now());
        changeLogMapper.insert(row);
    }

    private void publishEvent(FltDynamicLeg leg, FlightChangeDiffSupport.DiffResult diff) {
        if (reliableMessageRelay == null) {
            return;
        }
        String eventId = "flt-ing-" + leg.getId() + "-" + UUID.randomUUID();
        FlightDtos.FlightDynamicChangedEvent event = new FlightDtos.FlightDynamicChangedEvent(
                eventId, FlightDynamicServiceImpl.EVENT_FLIGHT_DYNAMIC_CHANGED, leg.getTenantId(), leg.getId(),
                leg.getCarrierCode(), leg.getFlightNo(), leg.getFlightDate(),
                leg.getDepAirportCode(), leg.getArrAirportCode(), leg.getActype(),
                leg.getFlightStatus(), leg.getPlanDepTimeLc(), leg.getPlanArrTimeLc(), leg.getRealDepTimeLc(),
                diff.changeCodes(), diff.oldActype(), leg.getLegType(),
                leg.getPlanDepTimeUtc(), leg.getPlanArrTimeUtc());
        reliableMessageRelay.send(FlightDynamicServiceImpl.FLIGHT_DOMAIN_BINDING, event, leg.getTenantId(), eventId);
    }

    private void recordIngestLog(Long tenantId, String sourceSystem, String sourceSegId,
                                 String carrier, String flightNo, FlightSsotDtos.StandardFlightSegmentDTO seg,
                                 String sha256, String rawJson, String status, Long legId, String errorMsg) {
        FltIngestLog logRow = new FltIngestLog();
        logRow.setTenantId(tenantId);
        logRow.setSourceSystem(sourceSystem);
        logRow.setSourceSegmentId(sourceSegId);
        logRow.setCarrierCode(carrier);
        logRow.setFlightNo(flightNo);
        logRow.setFlightDate(seg.getFlightDate());
        logRow.setDepAirportCode(upper(seg.getDepAirportCode()));
        logRow.setArrAirportCode(upper(seg.getArrAirportCode()));
        logRow.setPayloadSha256(sha256);
        logRow.setRawPayloadJson(rawJson);
        logRow.setProcessStatus(status);
        logRow.setDynamicLegId(legId);
        logRow.setErrorMessage(errorMsg);
        logRow.setReceivedTime(LocalDateTime.now());
        ingestLogMapper.insert(logRow);
    }

    private String resolveCategory(String carrier, String actype, String explicit) {
        if ("RFS".equals(actype)) {
            return "T";
        }
        if (StringUtils.hasText(explicit)) {
            return upper(explicit);
        }
        return ("CK".equals(carrier) || actype.endsWith("F")) ? "C" : "P";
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

    private String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }
}
