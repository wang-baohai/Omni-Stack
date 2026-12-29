package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgHistory;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgHistoryMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingAutoConfirmService;
import com.omni.booking.service.BookingService;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.booking.service.SecondLegPaddingService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.ValidationScenario;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订舱主聚合根 CRUD 与核心生命周期服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    public static final String BOOKING_DOMAIN_BINDING = "booking-domain-out-0";

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgHistoryMapper historyMapper;
    private final BookingValidator bookingValidator;
    private final BookingAutoConfirmService autoConfirmService;
    private final SecondLegPaddingService secondLegPaddingService;
    private final RfsAttachmentService rfsAttachmentService;
    private final FlightInternalClient flightInternalClient;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingCoreDtos.ReservationVO> pageReservations(int pageNum, int pageSize,
                                                                      String keyword, String origin, String dest,
                                                                      String awbNo, String ownParticipantCode) {
        LambdaQueryWrapper<BkgReservation> wrapper = new LambdaQueryWrapper<BkgReservation>()
                .orderByDesc(BkgReservation::getId);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(BkgReservation::getReservationNo, kw)
                    .or().like(BkgReservation::getAwbNo, kw)
                    .or().like(BkgReservation::getCargoDesc, kw));
        }
        if (StringUtils.hasText(origin)) {
            wrapper.eq(BkgReservation::getOrigin, upper(origin));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(BkgReservation::getDest, upper(dest));
        }
        if (StringUtils.hasText(awbNo)) {
            wrapper.eq(BkgReservation::getAwbNo, awbNo.trim());
        }
        if (StringUtils.hasText(ownParticipantCode)) {
            wrapper.eq(BkgReservation::getOwnParticipantCode, upper(ownParticipantCode));
        }
        Page<BkgReservation> page = reservationMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingCoreDtos.ReservationVO> records = page.getRecords().stream().map(this::toReservationVO).toList();
        return new PageResult<>(records, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public BookingCoreDtos.ReservationVO getDetail(Long resId) {
        BkgReservation res = reservationMapper.selectById(resId);
        if (res == null) {
            throw new BusinessException(404, "订舱记录不存在或无权访问");
        }
        return toReservationVO(res);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingCoreDtos.ReservationVO create(BookingCoreDtos.BookingSaveRequest request, boolean portalMode) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        normalizeDiIfMissing(tenantId, request);

        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(tenantId)
                .userId(identity.userId())
                .username(identity.username())
                .portalMode(portalMode)
                .saveRequest(request)
                .build();
        bookingValidator.validate(ValidationScenario.CREATE, ctx);

        BkgReservation res = new BkgReservation();
        res.setTenantId(tenantId);
        res.setReservationNo("RES-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase(Locale.ROOT));
        applyReservationFields(res, request);
        // 门户创建禁止写入内部 owner_user_id / owner_unit_id
        if (!portalMode) {
            res.setOwnerUserId(identity.userId());
            ServiceDataScopeContext.ScopeInfo scope = ServiceDataScopeContext.get();
            res.setOwnerUnitId(scope != null ? scope.primaryUnitId() : null);
        }
        reservationMapper.insert(res);

        List<BkgSegment> savedSegments = new ArrayList<>();
        BigDecimal confirmedDeltaWeight = BigDecimal.ZERO;
        for (BookingCoreDtos.SegmentInput segInput : request.getSegments()) {
            if ("DEL".equalsIgnoreCase(segInput.getActionFlag())) {
                continue;
            }
            BkgSegment seg = buildNewSegment(tenantId, res, segInput);
            // 自动批复评估
            boolean confirmed = autoConfirmService.tryAutoConfirm(res, seg);
            segmentMapper.insert(seg);
            savedSegments.add(seg);
            if (confirmed && seg.getCfmWeight() != null) {
                confirmedDeltaWeight = confirmedDeltaWeight.add(seg.getCfmWeight());
            }
        }

        // 二程 RFS 卡班自动补订
        BkgSegment padded = secondLegPaddingService.padIfNeeded(res, savedSegments);
        if (padded != null) {
            savedSegments.add(padded);
        }

        // 二程补订之后执行 RFS 附件绑定与必传强校验（失败抛 400 触发整票回滚）
        rfsAttachmentService.bindAndVerifyMandatoryRfsAttachments(
                res.getId(), request.getAttachmentUploadIds(), savedSegments);

        recordHistory(tenantId, res.getId(), null, "CREATE", res, identity.username(), "创建订舱");
        sendDomainEvent(tenantId, "booking.created.v1", "CREATE", res, savedSegments, confirmedDeltaWeight);
        return toReservationVO(res);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingCoreDtos.ReservationVO update(Long resId, BookingCoreDtos.BookingSaveRequest request, boolean portalMode) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        BkgReservation existing = reservationMapper.selectById(resId);
        List<BkgSegment> existingSegments = existing != null
                ? segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getResId, resId))
                : List.of();
        normalizeDiIfMissing(tenantId, request);

        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(tenantId)
                .userId(identity.userId())
                .username(identity.username())
                .portalMode(portalMode)
                .saveRequest(request)
                .existingReservation(existing)
                .existingSegments(existingSegments)
                .build();
        bookingValidator.validate(ValidationScenario.UPDATE, ctx);

        // 修改前重置主表运价字段，待异步事件重新试算回写
        applyReservationFields(existing, request);
        existing.setRatePrice(null);
        existing.setFee(null);
        reservationMapper.updateById(existing);

        Map<Long, BkgSegment> dbMap = existingSegments.stream()
                .collect(Collectors.toMap(BkgSegment::getId, Function.identity()));
        List<BkgSegment> finalSegments = new ArrayList<>();
        BigDecimal newlyConfirmedWeight = BigDecimal.ZERO;

        for (BookingCoreDtos.SegmentInput segInput : request.getSegments()) {
            if (segInput.getId() != null && dbMap.containsKey(segInput.getId())) {
                BkgSegment dbSeg = dbMap.get(segInput.getId());
                if ("DEL".equalsIgnoreCase(segInput.getActionFlag())) {
                    segmentMapper.deleteById(dbSeg.getId());
                    continue;
                }
                // SS/UU 航段锁定：仅清除运价待重算；NN 航段允许修改
                dbSeg.setPrice(null);
                dbSeg.setFee(null);
                dbSeg.setShareRate(null);
                if ("NN".equals(dbSeg.getStatus())) {
                    updateMutableSegmentFields(dbSeg, segInput, existing);
                    if (autoConfirmService.tryAutoConfirm(existing, dbSeg)) {
                        newlyConfirmedWeight = newlyConfirmedWeight.add(dbSeg.getCfmWeight());
                    }
                }
                segmentMapper.updateById(dbSeg);
                finalSegments.add(dbSeg);
            } else if (!"DEL".equalsIgnoreCase(segInput.getActionFlag())) {
                BkgSegment added = buildNewSegment(tenantId, existing, segInput);
                if (autoConfirmService.tryAutoConfirm(existing, added)) {
                    newlyConfirmedWeight = newlyConfirmedWeight.add(added.getCfmWeight());
                }
                segmentMapper.insert(added);
                finalSegments.add(added);
            }
        }

        BkgSegment padded = secondLegPaddingService.padIfNeeded(existing, finalSegments);
        if (padded != null) {
            finalSegments.add(padded);
        }

        rfsAttachmentService.bindAndVerifyMandatoryRfsAttachments(
                existing.getId(), request.getAttachmentUploadIds(), finalSegments);

        recordHistory(tenantId, existing.getId(), null, "UPDATE", existing, identity.username(), "修改订舱");
        sendDomainEvent(tenantId, "booking.updated.v1", "UPDATE", existing, finalSegments, newlyConfirmedWeight);
        return toReservationVO(existing);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long resId) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        BkgReservation existing = reservationMapper.selectById(resId);
        List<BkgSegment> segments = existing != null
                ? segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getResId, resId))
                : List.of();

        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(tenantId)
                .userId(identity.userId())
                .username(identity.username())
                .existingReservation(existing)
                .existingSegments(segments)
                .build();
        bookingValidator.validate(ValidationScenario.DELETE, ctx);

        for (BkgSegment seg : segments) {
            segmentMapper.deleteById(seg.getId());
        }
        rfsAttachmentService.cascadeDeleteByResId(resId);
        reservationMapper.deleteById(resId);

        recordHistory(tenantId, resId, null, "DELETE", existing, identity.username(), "删除订舱");
        sendDomainEvent(tenantId, "booking.deleted.v1", "DELETE", existing, segments, BigDecimal.ZERO);
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, Object> preCreate(String origin, String dest) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        InternalServiceContracts.AirportBatchQuery q = new InternalServiceContracts.AirportBatchQuery();
        q.setTenantId(tenantId);
        q.setAirportCodes(List.of(upper(origin), upper(dest)));
        R<Map<String, InternalServiceContracts.AirportDTO>> resp = flightInternalClient.batchGetAirports(tenantId, q);
        Map<String, InternalServiceContracts.AirportDTO> map =
                (resp != null && resp.getCode() == 200 && resp.getData() != null) ? resp.getData() : Map.of();
        InternalServiceContracts.AirportDTO ori = map.get(upper(origin));
        InternalServiceContracts.AirportDTO dst = map.get(upper(dest));
        boolean inter = (ori != null && "I".equalsIgnoreCase(ori.getDi()))
                || (dst != null && "I".equalsIgnoreCase(dst.getDi()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("origin", upper(origin));
        result.put("dest", upper(dest));
        result.put("di", inter ? "I" : "D");
        result.put("measUnit", ori != null && StringUtils.hasText(ori.getMeasUnit()) ? ori.getMeasUnit() : "CM");
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public List<Map<String, Object>> getFlightTimes(String depAirportCode, String arrAirportCode, LocalDate flightDate) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        LocalDate date = flightDate != null ? flightDate : LocalDate.now();
        R<List<InternalServiceContracts.DynamicLegDTO>> resp = flightInternalClient.listDynamicsByDateRange(
                tenantId, tenantId, date, date, upper(depAirportCode), upper(arrAirportCode), true);
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            return List.of();
        }
        return resp.getData().stream().map(leg -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("dynamicLegId", leg.getId());
            m.put("carrierCode", leg.getCarrierCode());
            m.put("flightNo", leg.getFlightNo());
            m.put("flightDate", leg.getFlightDate());
            m.put("actype", leg.getActype());
            m.put("planDepTimeLc", leg.getPlanDepTimeLc());
            m.put("planArrTimeLc", leg.getPlanArrTimeLc());
            return m;
        }).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateEstPullWeight(BookingCoreDtos.EstPullWeightRequest request) {
        BkgSegment seg = segmentMapper.selectById(request.getSegmentId());
        if (seg == null) {
            throw new BusinessException(404, "订舱航段不存在");
        }
        BigDecimal newEst = request.getEstPullWeight().setScale(3, RoundingMode.HALF_UP);
        seg.setEstPullWeight(newEst);
        segmentMapper.updateById(seg);

        // 父航段变更预估拉货重按比例级联到所有 SS 子航段
        List<BkgSegment> children = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getParentSegmentId, seg.getId())
                .eq(BkgSegment::getStatus, "SS"));
        if (!children.isEmpty() && seg.getCfmWeight() != null && seg.getCfmWeight().compareTo(BigDecimal.ZERO) > 0) {
            for (BkgSegment child : children) {
                BigDecimal childWeight = child.getCfmWeight() != null ? child.getCfmWeight() : BigDecimal.ZERO;
                BigDecimal ratio = childWeight.divide(seg.getCfmWeight(), 6, RoundingMode.HALF_UP);
                child.setEstPullWeight(newEst.multiply(ratio).setScale(3, RoundingMode.HALF_UP));
                segmentMapper.updateById(child);
            }
        }
    }

    /** {@inheritDoc} */
    @Override
    public BookingCoreDtos.ReservationVO toReservationVO(BkgReservation r) {
        List<BookingCoreDtos.SegmentVO> segs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                        .eq(BkgSegment::getResId, r.getId())
                        .orderByAsc(BkgSegment::getId))
                .stream().map(this::toSegmentVO).toList();
        List<BookingCoreDtos.AttachmentVO> atts = rfsAttachmentService.listByResId(r.getId());
        return new BookingCoreDtos.ReservationVO(
                r.getId(), r.getReservationNo(), r.getAwbPrefix(), r.getAwbNo(), r.getAwbType(),
                r.getParentResId(), r.getBookedFrom(), r.getOwnParticipantCode(), r.getAccAgentCode(),
                r.getVipParticipantCode(), r.getOrigin(), r.getTransfer1(), r.getTransfer2(), r.getTransfer3(),
                r.getDest(), r.getDi(), r.getPieces(), fmt3(r.getWeight()), fmt3(r.getChargeWeight()),
                fmt3(r.getVolume()), r.getDimsDesc(), r.getMeasUnit(), r.getCommodityCode(), r.getCargoDesc(),
                r.getSphcd(), r.getUldFlag(), r.getProductCode(), r.getSalesPolicyCode(), r.getLimitFlag(),
                fmt4(r.getRatePrice()), fmt4(r.getFee()), r.getRemarks(),
                r.getOwnerUserId(), r.getOwnerUnitId(), r.getVersion(), segs, atts);
    }

    private BookingCoreDtos.SegmentVO toSegmentVO(BkgSegment s) {
        return new BookingCoreDtos.SegmentVO(
                s.getId(), s.getResId(), s.getParentResId(), s.getParentSegmentId(),
                s.getDepAirportCode(), s.getArrAirportCode(), s.getCarrierCode(), s.getFlightNo(),
                s.getFlightDate(), s.getStd(), s.getActype(), s.getVoyageType(), s.getStatus(),
                s.getReqPieces(), fmt3(s.getReqWeight()), fmt3(s.getReqChargeWeight()), fmt3(s.getReqVolume()),
                s.getCfmPieces(), fmt3(s.getCfmWeight()), fmt3(s.getCfmChargeWeight()), fmt3(s.getCfmVolume()),
                s.getArrPieces(), fmt3(s.getArrWeight()), fmt3(s.getArrChargeWeight()), fmt3(s.getArrVolume()),
                s.getReqUldJson(), s.getBlnUldJson(), s.getAccFlightNo(), s.getAccFlightDate(),
                s.getSalesPolicyCode(), s.getAutoConfirm(), s.getRuleConfirmedId(),
                fmt3(s.getEstPullWeight()), fmt4(s.getEstPullFee()),
                fmt4(s.getPrice()), fmt4(s.getFee()), fmt4(s.getShareRate()),
                s.getRatingResult(), s.getRatingScore(),
                s.getSegRemarks(), s.getUldRemarks(), s.getAllocateRemarks(), s.getEditSegReason(), s.getVersion());
    }

    private void normalizeDiIfMissing(Long tenantId, BookingCoreDtos.BookingSaveRequest req) {
        if (StringUtils.hasText(req.getDi())) {
            req.setDi(upper(req.getDi()));
            return;
        }
        try {
            Map<String, Object> pre = preCreate(req.getOrigin(), req.getDest());
            req.setDi(String.valueOf(pre.getOrDefault("di", "D")));
        } catch (Exception ex) {
            req.setDi("D");
        }
    }

    private void applyReservationFields(BkgReservation res, BookingCoreDtos.BookingSaveRequest req) {
        res.setAwbPrefix(StringUtils.hasText(req.getAwbPrefix()) ? req.getAwbPrefix().trim() : null);
        res.setAwbNo(StringUtils.hasText(req.getAwbNo()) ? req.getAwbNo().trim() : null);
        res.setAwbType(StringUtils.hasText(req.getAwbNo()) ? "B" : "A");
        res.setBookedFrom(StringUtils.hasText(req.getBookedFrom()) ? upper(req.getBookedFrom()) : "WEB");
        res.setAgentPartnerId(req.getAgentPartnerId());
        res.setOwnParticipantCode(upper(req.getOwnParticipantCode()));
        res.setAccAgentCode(StringUtils.hasText(req.getAccAgentCode()) ? upper(req.getAccAgentCode()) : upper(req.getOwnParticipantCode()));
        res.setVipParticipantCode(StringUtils.hasText(req.getVipParticipantCode()) ? upper(req.getVipParticipantCode()) : null);
        res.setOrigin(upper(req.getOrigin()));
        res.setTransfer1(StringUtils.hasText(req.getTransfer1()) ? upper(req.getTransfer1()) : null);
        res.setTransfer2(StringUtils.hasText(req.getTransfer2()) ? upper(req.getTransfer2()) : null);
        res.setTransfer3(StringUtils.hasText(req.getTransfer3()) ? upper(req.getTransfer3()) : null);
        res.setDest(upper(req.getDest()));
        res.setDi(upper(req.getDi()));
        res.setPieces(req.getPieces());
        res.setWeight(req.getWeight().setScale(3, RoundingMode.HALF_UP));
        res.setChargeWeight(req.getChargeWeight().setScale(3, RoundingMode.HALF_UP));
        res.setVolume(req.getVolume().setScale(3, RoundingMode.HALF_UP));
        res.setDimsDesc(req.getDimsDesc());
        res.setMeasUnit(StringUtils.hasText(req.getMeasUnit()) ? upper(req.getMeasUnit()) : "CM");
        res.setDensity(req.getDensity());
        res.setCommodityCode(StringUtils.hasText(req.getCommodityCode()) ? upper(req.getCommodityCode()) : null);
        res.setCargoDesc(req.getCargoDesc().trim());
        res.setSphcd(StringUtils.hasText(req.getSphcd()) ? upper(req.getSphcd()) : null);
        res.setUldFlag("Y".equalsIgnoreCase(req.getUldFlag()) ? "Y" : "N");
        res.setProductCode(StringUtils.hasText(req.getProductCode()) ? upper(req.getProductCode()) : null);
        res.setSalesPolicyCode(StringUtils.hasText(req.getSalesPolicyCode()) ? upper(req.getSalesPolicyCode()) : null);
        res.setLimitFlag(req.getLimitFlag());
        res.setRemarks(req.getRemarks());
    }

    private BkgSegment buildNewSegment(Long tenantId, BkgReservation res, BookingCoreDtos.SegmentInput segInput) {
        BkgSegment seg = new BkgSegment();
        seg.setTenantId(tenantId);
        seg.setResId(res.getId());
        seg.setStatus("NN");
        seg.setAutoConfirm("N");
        seg.setBookedTime(LocalDateTime.now());
        updateMutableSegmentFields(seg, segInput, res);
        return seg;
    }

    private void updateMutableSegmentFields(BkgSegment seg, BookingCoreDtos.SegmentInput in, BkgReservation res) {
        seg.setDepAirportCode(upper(in.getDepAirportCode()));
        seg.setArrAirportCode(upper(in.getArrAirportCode()));
        seg.setCarrierCode(upper(in.getCarrierCode()));
        seg.setFlightNo(in.getFlightNo().trim());
        seg.setFlightDate(in.getFlightDate());
        seg.setStd(in.getStd());
        seg.setActype(StringUtils.hasText(in.getActype()) ? upper(in.getActype()) : null);
        seg.setVoyageType(StringUtils.hasText(in.getVoyageType()) ? upper(in.getVoyageType()) : "S");
        seg.setBookingClass(StringUtils.hasText(in.getBookingClass()) ? upper(in.getBookingClass()) : "A");
        seg.setReqPieces(in.getReqPieces());
        seg.setReqWeight(in.getReqWeight().setScale(3, RoundingMode.HALF_UP));
        seg.setReqChargeWeight(in.getReqChargeWeight().setScale(3, RoundingMode.HALF_UP));
        seg.setReqVolume(in.getReqVolume().setScale(3, RoundingMode.HALF_UP));
        seg.setUdp(in.getUdp());
        seg.setMdp(in.getMdp());
        seg.setLdp(in.getLdp());
        seg.setLdc(in.getLdc());
        seg.setReqUldJson(toJson(in.getReqUld()));
        seg.setBlnUldJson(toJson(in.getBlnUld()));
        seg.setSalesPolicyCode(StringUtils.hasText(in.getSalesPolicyCode())
                ? upper(in.getSalesPolicyCode()) : res.getSalesPolicyCode());
        seg.setSegRemarks(in.getSegRemarks());
        seg.setUldRemarks(in.getUldRemarks());
        seg.setAllocateRemarks(in.getAllocateRemarks());
    }

    private void recordHistory(Long tenantId, Long resId, Long segId, String action,
                               Object snapshot, String operator, String remark) {
        BkgHistory h = new BkgHistory();
        h.setTenantId(tenantId);
        h.setResId(resId);
        h.setOperateSegmentId(segId);
        h.setAction(action);
        h.setAfterJson(toJson(snapshot));
        h.setOperatorBy(StringUtils.hasText(operator) ? operator : "system");
        h.setOperateTime(LocalDateTime.now());
        historyMapper.insert(h);
    }

    private void sendDomainEvent(Long tenantId, String eventType, String action,
                                 BkgReservation res, List<BkgSegment> segs, BigDecimal deltaWeight) {
        String eventId = "bkg-" + action.toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID().toString().replace("-", "");
        BookingCoreDtos.BookingDomainEvent evt = new BookingCoreDtos.BookingDomainEvent();
        evt.setEventId(eventId);
        evt.setEventType(eventType);
        evt.setTenantId(tenantId);
        evt.setResId(res.getId());
        evt.setReservationNo(res.getReservationNo());
        evt.setAwbPrefix(res.getAwbPrefix());
        evt.setAwbNo(res.getAwbNo());
        evt.setOwnParticipantCode(res.getOwnParticipantCode());
        evt.setAccAgentCode(res.getAccAgentCode());
        evt.setVipParticipantCode(res.getVipParticipantCode());
        evt.setOrigin(res.getOrigin());
        evt.setDest(res.getDest());
        evt.setDi(res.getDi());
        evt.setSalesPolicyCode(res.getSalesPolicyCode());
        evt.setProductCode(res.getProductCode());
        evt.setCommodityCode(res.getCommodityCode());
        evt.setSphcd(res.getSphcd());
        if (segs != null && !segs.isEmpty()) {
            evt.setFlightDate(segs.getFirst().getFlightDate());
            evt.setFlightNo(segs.getFirst().getCarrierCode() + segs.getFirst().getFlightNo());
        }
        evt.setDeltaWeight(deltaWeight);
        evt.setAction(action);
        reliableMessageRelay.send(BOOKING_DOMAIN_BINDING, evt, tenantId, eventId);
    }

    private String toJson(Object obj) {
        if (obj == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return obj.toString();
        }
    }

    private String fmt3(BigDecimal v) {
        return v != null ? v.setScale(3, RoundingMode.HALF_UP).toPlainString() : null;
    }

    private String fmt4(BigDecimal v) {
        return v != null ? v.setScale(4, RoundingMode.HALF_UP).toPlainString() : null;
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
