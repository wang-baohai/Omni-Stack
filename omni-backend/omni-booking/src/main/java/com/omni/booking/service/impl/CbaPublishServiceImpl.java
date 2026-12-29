package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.entity.BkgCbaFlightOperation;
import com.omni.booking.entity.BkgCbaFlightRemark;
import com.omni.booking.entity.BkgCbaFlightRemarkLog;
import com.omni.booking.entity.BkgCbaMsgLog;
import com.omni.booking.entity.BkgCbaPublish;
import com.omni.booking.entity.BkgCbaPublishContent;
import com.omni.booking.entity.BkgCbaPublishLeg;
import com.omni.booking.entity.BkgPullGoodsItem;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgCbaFlightOperationMapper;
import com.omni.booking.mapper.BkgCbaFlightRemarkLogMapper;
import com.omni.booking.mapper.BkgCbaFlightRemarkMapper;
import com.omni.booking.mapper.BkgCbaMsgLogMapper;
import com.omni.booking.mapper.BkgCbaPublishContentMapper;
import com.omni.booking.mapper.BkgCbaPublishLegMapper;
import com.omni.booking.mapper.BkgCbaPublishMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.CbaPublishService;
import com.omni.booking.service.PreloadingSimulatorService;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * CBA 装机计划全模态、双粒度备注审计、操作台账、PDF/CSV 打印导出与逐航段 FBL/4 发送服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
public class CbaPublishServiceImpl implements CbaPublishService {

    public static final String CBA_OUTBOX_BINDING = "cba-domain-out-0";

    /** 无单号占位单无子票时仅允许含 PER/XPS/MLS 特货入 CBA 池 */
    private static final Set<String> NO_AWB_CBA_ALLOWED_SPH = Set.of("PER", "XPS", "MLS");

    private final BkgSegmentMapper segmentMapper;
    private final BkgReservationMapper reservationMapper;
    private final BkgPullGoodsItemMapper pullGoodsItemMapper;
    private final BkgCbaFlightRemarkMapper flightRemarkMapper;
    private final BkgCbaPublishMapper publishMapper;
    private final BkgCbaPublishLegMapper publishLegMapper;
    private final BkgCbaPublishContentMapper publishContentMapper;
    private final BkgCbaMsgLogMapper msgLogMapper;
    private final PreloadingSimulatorService preloadingSimulatorService;
    private final FblMessageSimulator fblMessageSimulator;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;
    private final BkgCbaFlightOperationMapper operationMapper;
    private final BkgCbaFlightRemarkLogMapper remarkLogMapper;

    /** 兼容既有单测/IT 12 参构造 */
    public CbaPublishServiceImpl(BkgSegmentMapper segmentMapper,
                                 BkgReservationMapper reservationMapper,
                                 BkgPullGoodsItemMapper pullGoodsItemMapper,
                                 BkgCbaFlightRemarkMapper flightRemarkMapper,
                                 BkgCbaPublishMapper publishMapper,
                                 BkgCbaPublishLegMapper publishLegMapper,
                                 BkgCbaPublishContentMapper publishContentMapper,
                                 BkgCbaMsgLogMapper msgLogMapper,
                                 PreloadingSimulatorService preloadingSimulatorService,
                                 FblMessageSimulator fblMessageSimulator,
                                 ReliableMessageRelay reliableMessageRelay,
                                 ObjectMapper objectMapper) {
        this(segmentMapper, reservationMapper, pullGoodsItemMapper, flightRemarkMapper,
                publishMapper, publishLegMapper, publishContentMapper, msgLogMapper,
                preloadingSimulatorService, fblMessageSimulator, reliableMessageRelay, objectMapper,
                null, null);
    }

    @Autowired
    public CbaPublishServiceImpl(BkgSegmentMapper segmentMapper,
                                 BkgReservationMapper reservationMapper,
                                 BkgPullGoodsItemMapper pullGoodsItemMapper,
                                 BkgCbaFlightRemarkMapper flightRemarkMapper,
                                 BkgCbaPublishMapper publishMapper,
                                 BkgCbaPublishLegMapper publishLegMapper,
                                 BkgCbaPublishContentMapper publishContentMapper,
                                 BkgCbaMsgLogMapper msgLogMapper,
                                 PreloadingSimulatorService preloadingSimulatorService,
                                 FblMessageSimulator fblMessageSimulator,
                                 ReliableMessageRelay reliableMessageRelay,
                                 ObjectMapper objectMapper,
                                 BkgCbaFlightOperationMapper operationMapper,
                                 BkgCbaFlightRemarkLogMapper remarkLogMapper) {
        this.segmentMapper = segmentMapper;
        this.reservationMapper = reservationMapper;
        this.pullGoodsItemMapper = pullGoodsItemMapper;
        this.flightRemarkMapper = flightRemarkMapper;
        this.publishMapper = publishMapper;
        this.publishLegMapper = publishLegMapper;
        this.publishContentMapper = publishContentMapper;
        this.msgLogMapper = msgLogMapper;
        this.preloadingSimulatorService = preloadingSimulatorService;
        this.fblMessageSimulator = fblMessageSimulator;
        this.reliableMessageRelay = reliableMessageRelay;
        this.objectMapper = objectMapper;
        this.operationMapper = operationMapper;
        this.remarkLogMapper = remarkLogMapper;
    }

    /** {@inheritDoc} */
    @Override
    public BookingDownstreamDtos.CbaPreviewVO previewFlightCba(String carrierCode, String flightNo,
                                                               LocalDate flightDate, String airportCode,
                                                               String cbaType) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String carrier = carrierCode.trim().toUpperCase(Locale.ROOT);
        String fltNo = flightNo.trim().toUpperCase(Locale.ROOT);
        String airport = airportCode.trim().toUpperCase(Locale.ROOT);
        String resolvedType = StringUtils.hasText(cbaType) ? cbaType.trim().toUpperCase(Locale.ROOT) : "INT";

        List<BkgSegment> ssSegments = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getCarrierCode, carrier)
                .eq(BkgSegment::getFlightNo, fltNo)
                .eq(BkgSegment::getFlightDate, flightDate)
                .eq(BkgSegment::getDepAirportCode, airport)
                .eq(BkgSegment::getStatus, "SS"));

        Set<Long> resIds = ssSegments.stream().map(BkgSegment::getResId).collect(Collectors.toSet());
        Map<Long, BkgReservation> resMap = resIds.isEmpty()
                ? Map.of()
                : reservationMapper.selectBatchIds(resIds).stream()
                .collect(Collectors.toMap(BkgReservation::getId, r -> r, (a, b) -> a));

        // 识别拥有已确认子段的父段，避免父子双重计重
        Set<Long> parentSegIdsWithConfirmedChildren = ssSegments.stream()
                .map(BkgSegment::getParentSegmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<BookingDownstreamDtos.CbaContentItemVO> items = new ArrayList<>();
        int totalPcs = 0;
        BigDecimal totalWeight = BigDecimal.ZERO;
        BigDecimal totalVol = BigDecimal.ZERO;
        int uldCount = 0;
        String actype = null;
        LocalDateTime deptTime = null;

        for (BkgSegment seg : ssSegments) {
            if (parentSegIdsWithConfirmedChildren.contains(seg.getId())) {
                // 父单已拆出 SS 子票，按子票明细计入避免重复计重
                continue;
            }
            BkgReservation res = resMap.get(seg.getResId());
            if (res == null) {
                continue;
            }
            // 无运单号母单且无已确认子票：仅含 PER/XPS/MLS 特货时才允许入 CBA 池
            if (!StringUtils.hasText(res.getAwbNo()) && !containsAnyAllowedSph(res.getSphcd())) {
                continue;
            }
            if (actype == null && StringUtils.hasText(seg.getActype())) {
                actype = seg.getActype();
            }
            if (deptTime == null && seg.getStd() != null) {
                deptTime = seg.getStd();
            }
            int pcs = seg.getCfmPieces() != null ? seg.getCfmPieces() : 0;
            BigDecimal w = safe(seg.getCfmWeight());
            BigDecimal v = safe(seg.getCfmVolume());
            totalPcs += pcs;
            totalWeight = totalWeight.add(w);
            totalVol = totalVol.add(v);
            if (StringUtils.hasText(seg.getBlnUldJson()) || StringUtils.hasText(seg.getReqUldJson())) {
                uldCount++;
            }
            items.add(new BookingDownstreamDtos.CbaContentItemVO(
                    res.getId(), res.getParentResId(), seg.getId(),
                    seg.getDepAirportCode(), seg.getArrAirportCode(),
                    res.getAwbPrefix(), res.getAwbNo(), res.getOwnParticipantCode(),
                    seg.getCbaPriority() != null ? seg.getCbaPriority().setScale(2, RoundingMode.HALF_UP).toPlainString() : null,
                    pcs, fmt3(w), fmt3(v), res.getCargoDesc(),
                    StringUtils.hasText(seg.getBlnUldJson()) ? seg.getBlnUldJson() : seg.getReqUldJson(),
                    res.getSphcd(), seg.getSalesPolicyCode(), seg.getRatingResult(), "BOOKING"));
        }

        // 合并补运至此航班的拉货补运明细
        List<BkgPullGoodsItem> pullItems = pullGoodsItemMapper.selectList(new LambdaQueryWrapper<BkgPullGoodsItem>()
                .eq(BkgPullGoodsItem::getRepCarrierCode, carrier)
                .eq(BkgPullGoodsItem::getRepFlightNo, fltNo)
                .eq(BkgPullGoodsItem::getRepFlightDate, flightDate)
                .eq(BkgPullGoodsItem::getDepAirportCode, airport));
        for (BkgPullGoodsItem pi : pullItems) {
            int pcs = pi.getRepPieces() != null ? pi.getRepPieces() : 0;
            BigDecimal w = safe(pi.getRepWeight());
            totalPcs += pcs;
            totalWeight = totalWeight.add(w);
            items.add(new BookingDownstreamDtos.CbaContentItemVO(
                    pi.getResId() != null ? pi.getResId() : 0L, null, pi.getId(),
                    pi.getDepAirportCode(), pi.getArrAirportCode(),
                    pi.getAwbPrefix(), pi.getAwbNo(), "PULL_GOODS",
                    "0.00", pcs, fmt3(w), "0.000", "PULL GOODS REPLENISH (" + pi.getBoardNo() + ")",
                    pi.getBoardNo(), null, null, null, "PULL_GOODS"));
        }

        items.sort(Comparator.comparing(
                i -> i.cbaPriority() != null ? new BigDecimal(i.cbaPriority()) : new BigDecimal("9999")));

        BkgCbaFlightRemark remarkRow = flightRemarkMapper.selectOne(new LambdaQueryWrapper<BkgCbaFlightRemark>()
                .eq(BkgCbaFlightRemark::getCarrierCode, carrier)
                .eq(BkgCbaFlightRemark::getFlightNo, fltNo)
                .eq(BkgCbaFlightRemark::getFlightDate, flightDate)
                .eq(BkgCbaFlightRemark::getOrigin, airport)
                .last("LIMIT 1"));

        Integer latestVer = resolveLatestPublishCount(carrier, fltNo, flightDate, airport);
        BookingDownstreamDtos.PreloadingPlanStatusVO preloading = preloadingSimulatorService.evaluate(
                tenantId, carrier, fltNo, flightDate, airport, totalWeight, totalVol, uldCount);

        return new BookingDownstreamDtos.CbaPreviewVO(
                resolvedType, carrier, fltNo, flightDate, airport, actype, deptTime,
                remarkRow != null ? remarkRow.getRemark() : null,
                totalPcs, fmt3(totalWeight), fmt3(totalVol), latestVer, preloading, items);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveCbaPriorities(List<BookingDownstreamDtos.CbaPriorityItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        BkgSegment first = null;
        for (BookingDownstreamDtos.CbaPriorityItem item : items) {
            BkgSegment seg = segmentMapper.selectById(item.getSegmentId());
            if (seg == null) {
                throw new BusinessException(404, "订舱航段不存在: " + item.getSegmentId());
            }
            if (first == null) {
                first = seg;
            }
            seg.setCbaPriority(item.getCbaPriority() != null
                    ? item.getCbaPriority().setScale(2, RoundingMode.HALF_UP) : null);
            segmentMapper.updateById(seg);
        }
        if (first != null) {
            recordOperation(first.getTenantId(), first.getCarrierCode(), first.getFlightNo(),
                    first.getFlightDate(), first.getDepAirportCode(), "INT", "SOR",
                    currentUsername(), "更新 CBA 装机优先级(" + items.size() + "条)");
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveFlightRemark(BookingDownstreamDtos.CbaFlightRemarkRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String carrier = req.getCarrierCode().trim().toUpperCase(Locale.ROOT);
        String fltNo = req.getFlightNo().trim().toUpperCase(Locale.ROOT);
        String origin = req.getOrigin().trim().toUpperCase(Locale.ROOT);
        String dest = StringUtils.hasText(req.getDest()) ? req.getDest().trim().toUpperCase(Locale.ROOT) : null;
        String remarkType = StringUtils.hasText(dest) ? "LEG" : "AIRPORT";

        LambdaQueryWrapper<BkgCbaFlightRemark> q = new LambdaQueryWrapper<BkgCbaFlightRemark>()
                .eq(BkgCbaFlightRemark::getCarrierCode, carrier)
                .eq(BkgCbaFlightRemark::getFlightNo, fltNo)
                .eq(BkgCbaFlightRemark::getFlightDate, req.getFlightDate())
                .eq(BkgCbaFlightRemark::getOrigin, origin)
                .last("LIMIT 1");
        if (dest != null) {
            q.eq(BkgCbaFlightRemark::getDest, dest);
        } else {
            q.isNull(BkgCbaFlightRemark::getDest);
        }
        BkgCbaFlightRemark existing = flightRemarkMapper.selectOne(q);
        String oldRemark = existing != null ? existing.getRemark() : null;
        Long remarkId;

        if (existing == null) {
            BkgCbaFlightRemark row = new BkgCbaFlightRemark();
            row.setTenantId(tenantId);
            row.setCarrierCode(carrier);
            row.setFlightNo(fltNo);
            row.setFlightDate(req.getFlightDate());
            row.setOrigin(origin);
            row.setDest(dest);
            row.setRemarkType(remarkType);
            row.setRemark(req.getRemark());
            flightRemarkMapper.insert(row);
            remarkId = row.getId();
        } else {
            existing.setRemark(req.getRemark());
            existing.setRemarkType(remarkType);
            flightRemarkMapper.updateById(existing);
            remarkId = existing.getId();
        }

        if (remarkLogMapper != null) {
            BkgCbaFlightRemarkLog logRow = new BkgCbaFlightRemarkLog();
            logRow.setTenantId(tenantId);
            logRow.setRemarkId(remarkId != null ? remarkId : 0L);
            logRow.setCarrierCode(carrier);
            logRow.setFlightNo(fltNo);
            logRow.setFlightDate(req.getFlightDate());
            logRow.setOrigin(origin);
            logRow.setDest(dest);
            logRow.setRemarkType(remarkType);
            logRow.setOldRemark(oldRemark);
            logRow.setNewRemark(req.getRemark());
            logRow.setOperatorBy(currentUsername());
            logRow.setOperateTime(LocalDateTime.now());
            remarkLogMapper.insert(logRow);
        }
        recordOperation(tenantId, carrier, fltNo, req.getFlightDate(), origin, "INT", "SAV",
                currentUsername(), "保存 " + remarkType + " 级 CBA 备注");
    }

    /** {@inheritDoc} */
    @Override
    public List<BkgCbaFlightRemarkLog> listRemarkLogs(String carrierCode, String flightNo,
                                                      LocalDate flightDate, String origin) {
        if (remarkLogMapper == null) {
            return List.of();
        }
        LambdaQueryWrapper<BkgCbaFlightRemarkLog> w = new LambdaQueryWrapper<BkgCbaFlightRemarkLog>()
                .orderByDesc(BkgCbaFlightRemarkLog::getOperateTime);
        if (StringUtils.hasText(carrierCode)) {
            w.eq(BkgCbaFlightRemarkLog::getCarrierCode, carrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(flightNo)) {
            w.eq(BkgCbaFlightRemarkLog::getFlightNo, flightNo.trim().toUpperCase(Locale.ROOT));
        }
        if (flightDate != null) {
            w.eq(BkgCbaFlightRemarkLog::getFlightDate, flightDate);
        }
        if (StringUtils.hasText(origin)) {
            w.eq(BkgCbaFlightRemarkLog::getOrigin, origin.trim().toUpperCase(Locale.ROOT));
        }
        return remarkLogMapper.selectList(w);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingDownstreamDtos.CbaPublishVO publishCba(BookingDownstreamDtos.CbaPublishRequest req) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        BookingDownstreamDtos.CbaPreviewVO preview = previewFlightCba(
                req.getCarrierCode(), req.getFlightNo(), req.getFlightDate(), req.getAirportCode(), req.getCbaType());

        BkgCbaFlightOperation op = recordOperation(tenantId, preview.carrierCode(), preview.flightNo(),
                preview.flightDate(), preview.airportCode(), preview.cbaType(), "PUB",
                identity.username(), "发布 CBA v" + (preview.latestPublishCount() + 1));

        int nextVer = preview.latestPublishCount() + 1;
        BkgCbaPublish pub = new BkgCbaPublish();
        pub.setTenantId(tenantId);
        pub.setCbaType(preview.cbaType());
        pub.setCarrierCode(preview.carrierCode());
        pub.setFlightNo(preview.flightNo());
        pub.setFlightDate(preview.flightDate());
        pub.setAirportCode(preview.airportCode());
        pub.setActype(preview.actype());
        pub.setDeptTime(preview.deptTime());
        pub.setFlightRemark(StringUtils.hasText(req.getFlightRemark()) ? req.getFlightRemark() : preview.flightRemark());
        pub.setPassNum(0);
        pub.setTotalPcs(preview.totalPcs());
        pub.setTotalWeight(new BigDecimal(preview.totalWeight()));
        pub.setTotalVol(new BigDecimal(preview.totalVol()));
        pub.setPublishCount(nextVer);
        pub.setLoadRatePct(new BigDecimal(preview.preloadingStatus().loadRatePct()));
        pub.setVolumeRatePct(new BigDecimal(preview.preloadingStatus().volumeRatePct()));
        pub.setOverloadWarning(preview.preloadingStatus().overloadWarning() ? 1 : 0);
        pub.setOperateId(op != null ? op.getId() : null);
        publishMapper.insert(pub);

        Map<String, List<BookingDownstreamDtos.CbaContentItemVO>> byDest = preview.items().stream()
                .collect(Collectors.groupingBy(BookingDownstreamDtos.CbaContentItemVO::dest,
                        LinkedHashMap::new, Collectors.toList()));
        if (byDest.isEmpty()) {
            byDest.put(preview.airportCode(), List.of());
        }

        List<BkgCbaPublishLeg> savedLegs = new ArrayList<>();
        List<BkgCbaPublishContent> savedContents = new ArrayList<>();
        for (Map.Entry<String, List<BookingDownstreamDtos.CbaContentItemVO>> entry : byDest.entrySet()) {
            List<BookingDownstreamDtos.CbaContentItemVO> group = entry.getValue();
            BkgCbaPublishLeg leg = new BkgCbaPublishLeg();
            leg.setTenantId(tenantId);
            leg.setPubId(pub.getId());
            leg.setOriAirportCode(preview.airportCode());
            leg.setDestiAirportCode(entry.getKey());
            leg.setTotalPcs(group.stream().mapToInt(i -> i.cfmPieces() != null ? i.cfmPieces() : 0).sum());
            leg.setTotalWeight(group.stream().map(i -> new BigDecimal(i.cfmWeight())).reduce(BigDecimal.ZERO, BigDecimal::add));
            leg.setTotalVol(group.stream().map(i -> new BigDecimal(i.cfmVolume())).reduce(BigDecimal.ZERO, BigDecimal::add));
            publishLegMapper.insert(leg);
            savedLegs.add(leg);

            for (BookingDownstreamDtos.CbaContentItemVO item : group) {
                BkgCbaPublishContent c = new BkgCbaPublishContent();
                c.setTenantId(tenantId);
                c.setPubId(pub.getId());
                c.setLegId(leg.getId());
                c.setResId(item.resId());
                c.setParentResId(item.parentResId());
                c.setSegmentId(item.segmentId());
                c.setIsRoot(item.parentResId() == null ? 1 : 0);
                c.setHasDetailRes(0);
                c.setOrigin(item.origin());
                c.setDest(item.dest());
                c.setAwbPrefix(item.awbPrefix());
                c.setAwbNo(item.awbNo());
                c.setOwnParticipantCode(item.ownParticipantCode());
                c.setCbaPriority(item.cbaPriority() != null ? new BigDecimal(item.cbaPriority()) : null);
                c.setCfmPieces(item.cfmPieces());
                c.setCfmWeight(new BigDecimal(item.cfmWeight()));
                c.setCfmVolume(new BigDecimal(item.cfmVolume()));
                c.setCargoDesc(item.cargoDesc());
                c.setSplUld(item.splUld());
                c.setSphcd(item.sphcd());
                c.setSalesPolicyCode(item.salesPolicyCode());
                c.setRatingResult(item.ratingResult());
                publishContentMapper.insert(c);
                savedContents.add(c);
            }
        }

        // 记录主 CBA 发布日志，并逐航段生成 FBL/4 日志（自动跳过无单号占位单）
        insertMsgLog(tenantId, pub, "CBA", "PUB", null, null, null, identity.username());
        String fullFblText = fblMessageSimulator.buildFblMessage(pub, savedLegs, savedContents);
        for (BkgCbaPublishLeg leg : savedLegs) {
            String legFbl = fblMessageSimulator.buildSingleLegFblMessage(pub, leg, savedContents);
            insertMsgLog(tenantId, pub, "FBL", "PUB", leg.getOriAirportCode(), leg.getDestiAirportCode(),
                    legFbl, identity.username());
        }

        sendCbaOutboxEvent(tenantId, "cba.published.v1", pub, null);
        sendCbaOutboxEvent(tenantId, "cba.fbl.v1", pub, fullFblText);

        return toPublishVO(pub, fullFblText);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingDownstreamDtos.CbaMsgLogVO resendFbl(Long pubId) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        BkgCbaPublish pub = publishMapper.selectById(pubId);
        if (pub == null) {
            throw new BusinessException(404, "CBA 发布记录不存在: " + pubId);
        }
        List<BkgCbaPublishLeg> legs = publishLegMapper.selectList(new LambdaQueryWrapper<BkgCbaPublishLeg>()
                .eq(BkgCbaPublishLeg::getPubId, pubId));
        List<BkgCbaPublishContent> contents = publishContentMapper.selectList(new LambdaQueryWrapper<BkgCbaPublishContent>()
                .eq(BkgCbaPublishContent::getPubId, pubId));
        String fblText = fblMessageSimulator.buildFblMessage(pub, legs, contents);
        BkgCbaMsgLog logRow = insertMsgLog(tenantId, pub, "FBL", "RESEND", pub.getAirportCode(),
                legs.isEmpty() ? null : legs.getFirst().getDestiAirportCode(), fblText, identity.username());
        sendCbaOutboxEvent(tenantId, "cba.fbl.v1", pub, fblText);
        return toMsgLogVO(logRow);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingDownstreamDtos.CbaPublishVO> pagePublishHistory(int pageNum, int pageSize,
                                                                             String carrierCode, String flightNo,
                                                                             LocalDate flightDate) {
        LambdaQueryWrapper<BkgCbaPublish> wrapper = new LambdaQueryWrapper<BkgCbaPublish>()
                .orderByDesc(BkgCbaPublish::getId);
        if (StringUtils.hasText(carrierCode)) {
            wrapper.eq(BkgCbaPublish::getCarrierCode, carrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(flightNo)) {
            wrapper.eq(BkgCbaPublish::getFlightNo, flightNo.trim().toUpperCase(Locale.ROOT));
        }
        if (flightDate != null) {
            wrapper.eq(BkgCbaPublish::getFlightDate, flightDate);
        }
        Page<BkgCbaPublish> page = publishMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingDownstreamDtos.CbaPublishVO> rows = page.getRecords().stream().map(pub -> {
            BkgCbaMsgLog latestFbl = msgLogMapper.selectOne(new LambdaQueryWrapper<BkgCbaMsgLog>()
                    .eq(BkgCbaMsgLog::getPubId, pub.getId())
                    .eq(BkgCbaMsgLog::getMessageType, "FBL")
                    .orderByDesc(BkgCbaMsgLog::getId)
                    .last("LIMIT 1"));
            return toPublishVO(pub, latestFbl != null ? latestFbl.getFblText() : null);
        }).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingDownstreamDtos.CbaMsgLogVO> listMsgLogs(Long pubId) {
        return msgLogMapper.selectList(new LambdaQueryWrapper<BkgCbaMsgLog>()
                        .eq(BkgCbaMsgLog::getPubId, pubId)
                        .orderByDesc(BkgCbaMsgLog::getId))
                .stream().map(this::toMsgLogVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingDownstreamDtos.CbaMsgLogVO> pageMsgLogs(int pageNum, int pageSize,
                                                                     String carrierCode, String flightNo,
                                                                     LocalDate flightDate, String messageType) {
        LambdaQueryWrapper<BkgCbaMsgLog> w = new LambdaQueryWrapper<BkgCbaMsgLog>()
                .orderByDesc(BkgCbaMsgLog::getId);
        if (StringUtils.hasText(carrierCode)) {
            w.eq(BkgCbaMsgLog::getCarrierCode, carrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(flightNo)) {
            w.eq(BkgCbaMsgLog::getFlightNo, flightNo.trim().toUpperCase(Locale.ROOT));
        }
        if (flightDate != null) {
            w.eq(BkgCbaMsgLog::getFlightDate, flightDate);
        }
        if (StringUtils.hasText(messageType)) {
            w.eq(BkgCbaMsgLog::getMessageType, messageType.trim().toUpperCase(Locale.ROOT));
        }
        Page<BkgCbaMsgLog> page = msgLogMapper.selectPage(new Page<>(pageNum, pageSize), w);
        List<BookingDownstreamDtos.CbaMsgLogVO> rows = page.getRecords().stream().map(this::toMsgLogVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<BkgCbaFlightOperation> listOperations(String carrierCode, String flightNo, LocalDate flightDate) {
        if (operationMapper == null) {
            return List.of();
        }
        LambdaQueryWrapper<BkgCbaFlightOperation> w = new LambdaQueryWrapper<BkgCbaFlightOperation>()
                .orderByDesc(BkgCbaFlightOperation::getOperateTime);
        if (StringUtils.hasText(carrierCode)) {
            w.eq(BkgCbaFlightOperation::getCarrierCode, carrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(flightNo)) {
            w.eq(BkgCbaFlightOperation::getFlightNo, flightNo.trim().toUpperCase(Locale.ROOT));
        }
        if (flightDate != null) {
            w.eq(BkgCbaFlightOperation::getFlightDate, flightDate);
        }
        return operationMapper.selectList(w);
    }

    /** {@inheritDoc} */
    @Override
    public byte[] exportCbaPdf(Long pubId) {
        BkgCbaPublish pub = publishMapper.selectById(pubId);
        if (pub == null) {
            throw new BusinessException(404, "CBA 发布记录不存在: " + pubId);
        }
        recordOperation(pub.getTenantId(), pub.getCarrierCode(), pub.getFlightNo(),
                pub.getFlightDate(), pub.getAirportCode(), pub.getCbaType(), "PRT",
                currentUsername(), "打印 CBA 装机计划 PDF v" + pub.getPublishCount());
        String summary = "CBA LOAD PLAN v" + pub.getPublishCount()
                + " | " + pub.getCarrierCode() + pub.getFlightNo() + "/" + pub.getFlightDate()
                + " | AP: " + pub.getAirportCode()
                + " | PCS: " + pub.getTotalPcs()
                + " | WT: " + fmt3(safe(pub.getTotalWeight())) + "KG"
                + " | VOL: " + fmt3(safe(pub.getTotalVol())) + "MC";
        return ExceedGoodsServiceImpl.buildMinimalPdf(summary);
    }

    /** {@inheritDoc} */
    @Override
    public byte[] exportCbaCsv(Long pubId) {
        BkgCbaPublish pub = publishMapper.selectById(pubId);
        if (pub == null) {
            throw new BusinessException(404, "CBA 发布记录不存在: " + pubId);
        }
        recordOperation(pub.getTenantId(), pub.getCarrierCode(), pub.getFlightNo(),
                pub.getFlightDate(), pub.getAirportCode(), pub.getCbaType(), "PRT",
                currentUsername(), "导出 CBA 装机计划明细 CSV v" + pub.getPublishCount());
        List<BkgCbaPublishContent> contents = publishContentMapper.selectList(
                new LambdaQueryWrapper<BkgCbaPublishContent>().eq(BkgCbaPublishContent::getPubId, pubId));
        StringBuilder sb = new StringBuilder("优先级,运单号,起飞站,目的站,代理人,件数,重量(kg),体积(m3),特货,板箱,货物品名\n");
        for (BkgCbaPublishContent c : contents) {
            String awb = StringUtils.hasText(c.getAwbNo()) ? c.getAwbPrefix() + "-" + c.getAwbNo() : "无单号占位";
            sb.append(String.format("%s,%s,%s,%s,%s,%d,%s,%s,%s,\"%s\",\"%s\"\n",
                    c.getCbaPriority() != null ? c.getCbaPriority().toPlainString() : "",
                    awb, c.getOrigin(), c.getDest(),
                    c.getOwnParticipantCode() != null ? c.getOwnParticipantCode() : "",
                    c.getCfmPieces() != null ? c.getCfmPieces() : 0,
                    fmt3(safe(c.getCfmWeight())), fmt3(safe(c.getCfmVolume())),
                    c.getSphcd() != null ? c.getSphcd() : "",
                    c.getSplUld() != null ? c.getSplUld().replace("\"", "'") : "",
                    c.getCargoDesc() != null ? c.getCargoDesc().replace("\"", "'") : ""));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private boolean containsAnyAllowedSph(String sphcd) {
        if (!StringUtils.hasText(sphcd)) {
            return false;
        }
        return Arrays.stream(sphcd.split("[,/\\s]+"))
                .map(String::trim)
                .map(s -> s.toUpperCase(Locale.ROOT))
                .anyMatch(NO_AWB_CBA_ALLOWED_SPH::contains);
    }

    private BkgCbaFlightOperation recordOperation(Long tenantId, String carrier, String fltNo, LocalDate date,
                                                  String airport, String cbaType, String opType,
                                                  String operator, String remark) {
        if (operationMapper == null) {
            return null;
        }
        Long existingCnt = operationMapper.selectCount(new LambdaQueryWrapper<BkgCbaFlightOperation>()
                .eq(BkgCbaFlightOperation::getCarrierCode, carrier)
                .eq(BkgCbaFlightOperation::getFlightNo, fltNo)
                .eq(BkgCbaFlightOperation::getFlightDate, date)
                .eq(BkgCbaFlightOperation::getAirportCode, airport)
                .eq(BkgCbaFlightOperation::getOperateType, opType));
        BkgCbaFlightOperation op = new BkgCbaFlightOperation();
        op.setTenantId(tenantId);
        op.setCarrierCode(carrier);
        op.setFlightNo(fltNo);
        op.setFlightDate(date);
        op.setAirportCode(airport);
        op.setCbaType(cbaType);
        op.setOperateType(opType);
        op.setOperateCount((existingCnt != null ? existingCnt.intValue() : 0) + 1);
        op.setOperatorBy(operator);
        op.setOperateTime(LocalDateTime.now());
        op.setRemark(remark);
        operationMapper.insert(op);
        return op;
    }

    private Integer resolveLatestPublishCount(String carrier, String fltNo, LocalDate flightDate, String airport) {
        BkgCbaPublish latest = publishMapper.selectOne(new LambdaQueryWrapper<BkgCbaPublish>()
                .eq(BkgCbaPublish::getCarrierCode, carrier)
                .eq(BkgCbaPublish::getFlightNo, fltNo)
                .eq(BkgCbaPublish::getFlightDate, flightDate)
                .eq(BkgCbaPublish::getAirportCode, airport)
                .orderByDesc(BkgCbaPublish::getPublishCount)
                .last("LIMIT 1"));
        return latest != null && latest.getPublishCount() != null ? latest.getPublishCount() : 0;
    }

    private BkgCbaMsgLog insertMsgLog(Long tenantId, BkgCbaPublish pub, String msgType, String opType,
                                      String legDep, String legArr, String fblText, String username) {
        BkgCbaMsgLog row = new BkgCbaMsgLog();
        row.setTenantId(tenantId);
        row.setPubId(pub.getId());
        row.setMessageType(msgType);
        row.setCbaType(pub.getCbaType());
        row.setOperateType(opType);
        row.setAcceptHost("SITA-GHA-SIM");
        row.setCarrierCode(pub.getCarrierCode());
        row.setFlightNo(pub.getFlightNo());
        row.setFlightDate(pub.getFlightDate());
        row.setAirportCode(pub.getAirportCode());
        row.setLegDepAirport(legDep);
        row.setLegArrAirport(legArr);
        row.setSendSeq(msgType + "-" + pub.getId() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        row.setFblText(fblText);
        row.setSendResult("SUCCESS");
        row.setSendResultRemark("仿真网关投递成功");
        row.setSendBy(username);
        row.setSendTime(LocalDateTime.now());
        msgLogMapper.insert(row);
        return row;
    }

    private void sendCbaOutboxEvent(Long tenantId, String eventType, BkgCbaPublish pub, String fblText) {
        String eventId = "cba-" + UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", eventType);
        envelope.put("tenantId", tenantId);
        envelope.put("pubId", pub.getId());
        envelope.put("carrierCode", pub.getCarrierCode());
        envelope.put("flightNo", pub.getFlightNo());
        envelope.put("flightDate", pub.getFlightDate().toString());
        envelope.put("airportCode", pub.getAirportCode());
        envelope.put("publishCount", pub.getPublishCount());
        if (fblText != null) {
            envelope.put("fblText", fblText);
        }
        try {
            String json = objectMapper.writeValueAsString(envelope);
            reliableMessageRelay.send(CBA_OUTBOX_BINDING, json, tenantId, eventId);
        } catch (Exception ex) {
            log.error("序列化 CBA Outbox 事件失败: {}", ex.getMessage(), ex);
            throw new BusinessException(500, "CBA 事件写入 Outbox 失败");
        }
    }

    private String currentUsername() {
        try {
            return ServiceIdentityContext.require().username();
        } catch (Exception ex) {
            return "system";
        }
    }

    private BookingDownstreamDtos.CbaPublishVO toPublishVO(BkgCbaPublish p, String fblText) {
        return new BookingDownstreamDtos.CbaPublishVO(
                p.getId(), p.getCbaType(), p.getCarrierCode(), p.getFlightNo(), p.getFlightDate(),
                p.getAirportCode(), p.getActype(), p.getFlightRemark(), p.getTotalPcs(),
                fmt3(safe(p.getTotalWeight())), fmt3(safe(p.getTotalVol())), p.getPublishCount(),
                p.getLoadRatePct() != null ? p.getLoadRatePct().setScale(2, RoundingMode.HALF_UP).toPlainString() : "0.00",
                p.getVolumeRatePct() != null ? p.getVolumeRatePct().setScale(2, RoundingMode.HALF_UP).toPlainString() : "0.00",
                Integer.valueOf(1).equals(p.getOverloadWarning()),
                fblText, p.getCreateTime());
    }

    private BookingDownstreamDtos.CbaMsgLogVO toMsgLogVO(BkgCbaMsgLog m) {
        return new BookingDownstreamDtos.CbaMsgLogVO(
                m.getId(), m.getPubId(), m.getMessageType(), m.getCarrierCode(), m.getFlightNo(),
                m.getFlightDate(), m.getAirportCode(), m.getSendSeq(), m.getFblText(),
                m.getSendResult(), m.getSendResultRemark(), m.getSendBy(), m.getSendTime());
    }

    private BigDecimal safe(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private String fmt3(BigDecimal v) {
        return v.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }
}
