package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.RfsAttachmentService;
import com.omni.booking.service.SecondLegPaddingService;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.ValidationScenario;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 单票无转有独立事务 Bean（REQUIRES_NEW 保证单行失败仅回滚该子票）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingAllocateTxService {

    /** 无转有自动 SS 容忍系数（120%） */
    private static final BigDecimal TOLERANCE_RATIO = new BigDecimal("1.20");

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BookingValidator bookingValidator;
    private final SecondLegPaddingService secondLegPaddingService;
    private final RfsAttachmentService rfsAttachmentService;
    private final SingleApproveTxService singleApproveTxService;
    private final ReliableMessageRelay reliableMessageRelay;

    /** 在独立 REQUIRES_NEW 事务中执行单条无转有子票拆分 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public BookingWorkbenchDtos.AllocateRowResult allocateOneRequiresNew(
            Long parentResId, BookingWorkbenchDtos.AllocateItemRequest item, boolean portalMode) {
        return allocateOneInCurrentTx(parentResId, item, portalMode);
    }

    /** 在当前事务中执行单条无转有子票拆分（便于单测与真实 MySQL IT 调用） */
    public BookingWorkbenchDtos.AllocateRowResult allocateOneInCurrentTx(
            Long parentResId, BookingWorkbenchDtos.AllocateItemRequest item, boolean portalMode) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        BkgReservation parent = reservationMapper.selectById(parentResId);
        List<BkgSegment> parentSegs = parent != null
                ? segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>().eq(BkgSegment::getResId, parentResId))
                : List.of();

        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(tenantId)
                .userId(identity.userId())
                .username(identity.username())
                .portalMode(portalMode)
                .existingReservation(parent)
                .existingSegments(parentSegs)
                .allocateAwbPrefix(item.getAwbPrefix().trim())
                .allocateAwbNo(item.getAwbNo().trim())
                .allocateDimsDesc(item.getDimsDesc())
                .build();
        bookingValidator.validate(ValidationScenario.ALLOCATE, ctx);

        // 按航段实时执行 SQL selectFactCapacity 校验 120% 容忍度（weight & volume）
        boolean autoSs = true;
        for (BkgSegment ps : parentSegs) {
            BigDecimal parentCfmW = safeZero(ps.getCfmWeight());
            BigDecimal parentCfmV = safeZero(ps.getCfmVolume());
            BkgSegmentMapper.FactCapacityRow live = segmentMapper.selectFactCapacity(ps.getId());
            BigDecimal usedW = live != null && live.usedWeight() != null ? live.usedWeight() : safeZero(ps.getArrWeight());
            BigDecimal usedV = live != null && live.usedVolume() != null ? live.usedVolume() : safeZero(ps.getArrVolume());
            BigDecimal maxAllowedW = parentCfmW.multiply(TOLERANCE_RATIO);
            BigDecimal maxAllowedV = parentCfmV.multiply(TOLERANCE_RATIO);
            if (usedW.add(item.getWeight()).compareTo(maxAllowedW) > 0
                    || usedV.add(item.getVolume()).compareTo(maxAllowedV) > 0) {
                autoSs = false;
                break;
            }
        }
        String childStatus = autoSs ? "SS" : "NN";

        BkgReservation childRes = new BkgReservation();
        childRes.setTenantId(tenantId);
        childRes.setReservationNo("SUB-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase(Locale.ROOT));
        childRes.setAwbPrefix(item.getAwbPrefix().trim());
        childRes.setAwbNo(item.getAwbNo().trim());
        childRes.setAwbType("B");
        childRes.setParentResId(parent.getId());
        childRes.setBookedFrom(portalMode ? "PORTAL" : "WEB");
        childRes.setAgentPartnerId(parent.getAgentPartnerId());
        childRes.setOwnParticipantCode(parent.getOwnParticipantCode());
        childRes.setAccAgentCode(parent.getAccAgentCode());
        childRes.setVipParticipantCode(parent.getVipParticipantCode());
        childRes.setOrigin(parent.getOrigin());
        childRes.setTransfer1(parent.getTransfer1());
        childRes.setTransfer2(parent.getTransfer2());
        childRes.setTransfer3(parent.getTransfer3());
        childRes.setDest(parent.getDest());
        childRes.setDi(parent.getDi());
        childRes.setPieces(item.getPieces());
        childRes.setWeight(scale3(item.getWeight()));
        childRes.setChargeWeight(scale3(item.getChargeWeight()));
        childRes.setVolume(scale3(item.getVolume()));
        childRes.setDimsDesc(StringUtils.hasText(item.getDimsDesc()) ? item.getDimsDesc() : parent.getDimsDesc());
        childRes.setMeasUnit(parent.getMeasUnit());
        childRes.setCommodityCode(parent.getCommodityCode());
        childRes.setCargoDesc(StringUtils.hasText(item.getCargoDesc()) ? item.getCargoDesc() : parent.getCargoDesc());
        childRes.setSphcd(StringUtils.hasText(item.getSphcd()) ? item.getSphcd() : parent.getSphcd());
        childRes.setUldFlag(parent.getUldFlag());
        childRes.setProductCode(parent.getProductCode());
        childRes.setSalesPolicyCode(parent.getSalesPolicyCode());
        childRes.setLimitFlag(parent.getLimitFlag());
        childRes.setRemarks(item.getRemarks());
        if (!portalMode) {
            childRes.setOwnerUserId(parent.getOwnerUserId());
            childRes.setOwnerUnitId(parent.getOwnerUnitId());
        }
        reservationMapper.insert(childRes);

        List<BkgSegment> childSegments = new ArrayList<>();
        for (BkgSegment ps : parentSegs) {
            BkgSegment cs = new BkgSegment();
            cs.setTenantId(tenantId);
            cs.setResId(childRes.getId());
            cs.setParentResId(parent.getId());
            cs.setParentSegmentId(ps.getId());
            cs.setDepAirportCode(ps.getDepAirportCode());
            cs.setArrAirportCode(ps.getArrAirportCode());
            cs.setCarrierCode(ps.getCarrierCode());
            cs.setFlightNo(ps.getFlightNo());
            cs.setFlightDate(ps.getFlightDate());
            cs.setStd(ps.getStd());
            cs.setActype(ps.getActype());
            cs.setVoyageType(ps.getVoyageType());
            cs.setBookingClass(ps.getBookingClass());
            cs.setStatus(childStatus);
            cs.setReqPieces(item.getPieces());
            cs.setReqWeight(scale3(item.getWeight()));
            cs.setReqChargeWeight(scale3(item.getChargeWeight()));
            cs.setReqVolume(scale3(item.getVolume()));
            if (autoSs) {
                cs.setCfmPieces(item.getPieces());
                cs.setCfmWeight(scale3(item.getWeight()));
                cs.setCfmChargeWeight(scale3(item.getChargeWeight()));
                cs.setCfmVolume(scale3(item.getVolume()));
                cs.setAccFlightNo(ps.getAccFlightNo());
                cs.setAccFlightDate(ps.getAccFlightDate());
                cs.setAutoConfirm("Y");
                // 自动 SS 子段按比例继承父段预估拉货重与拉货费
                if (ps.getEstPullWeight() != null && ps.getCfmWeight() != null
                        && ps.getCfmWeight().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal ratio = item.getWeight().divide(ps.getCfmWeight(), 6, RoundingMode.HALF_UP);
                    BigDecimal childEstPullW = ps.getEstPullWeight().multiply(ratio).setScale(3, RoundingMode.HALF_UP);
                    cs.setEstPullWeight(childEstPullW);
                    if (ps.getPrice() != null) {
                        cs.setEstPullFee(childEstPullW.multiply(ps.getPrice()).setScale(4, RoundingMode.HALF_UP));
                    } else if (ps.getEstPullFee() != null) {
                        cs.setEstPullFee(ps.getEstPullFee().multiply(ratio).setScale(4, RoundingMode.HALF_UP));
                    }
                }
            } else {
                cs.setAutoConfirm("N");
            }
            cs.setSalesPolicyCode(ps.getSalesPolicyCode());
            cs.setAllocateRemarks(ps.getAllocateRemarks());
            cs.setBookedTime(LocalDateTime.now());
            segmentMapper.insert(cs);
            childSegments.add(cs);
        }

        // 子票独立执行二程 RFS 补订与独立 RFS 附件强校验（严禁继承父票附件）
        BkgSegment padded = secondLegPaddingService.padIfNeeded(childRes, childSegments);
        if (padded != null) {
            childSegments.add(padded);
        }
        rfsAttachmentService.bindAndVerifyMandatoryRfsAttachments(
                childRes.getId(), item.getAttachmentUploadIds(), childSegments);

        // 子票自动 SS 时立即回算父航段 ARR_*
        if (autoSs) {
            for (BkgSegment ps : parentSegs) {
                singleApproveTxService.recalculateParentArrival(ps.getId());
            }
        }

        // 发送无转有子票创建 Outbox 事件
        String eventId = "bkg-alc-" + UUID.randomUUID().toString().replace("-", "");
        BookingCoreDtos.BookingDomainEvent evt = new BookingCoreDtos.BookingDomainEvent();
        evt.setEventId(eventId);
        evt.setEventType("booking.allocated.v1");
        evt.setTenantId(tenantId);
        evt.setResId(childRes.getId());
        evt.setReservationNo(childRes.getReservationNo());
        evt.setAwbPrefix(childRes.getAwbPrefix());
        evt.setAwbNo(childRes.getAwbNo());
        evt.setOwnParticipantCode(childRes.getOwnParticipantCode());
        evt.setAccAgentCode(childRes.getAccAgentCode());
        evt.setOrigin(childRes.getOrigin());
        evt.setDest(childRes.getDest());
        evt.setDi(childRes.getDi());
        evt.setSalesPolicyCode(childRes.getSalesPolicyCode());
        evt.setDeltaWeight(autoSs ? childRes.getWeight() : BigDecimal.ZERO);
        evt.setAction("ALLOCATE_" + childStatus);
        reliableMessageRelay.send(BookingServiceImpl.BOOKING_DOMAIN_BINDING, evt, tenantId, eventId);

        return new BookingWorkbenchDtos.AllocateRowResult(
                childRes.getAwbPrefix(), childRes.getAwbNo(), true, childRes.getId(), childStatus, null);
    }

    private BigDecimal safeZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private BigDecimal scale3(BigDecimal v) {
        return v.setScale(3, RoundingMode.HALF_UP);
    }
}
