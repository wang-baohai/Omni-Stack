package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgHistory;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgHistoryMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.validation.BookingValidationContext;
import com.omni.booking.validation.BookingValidationHandler;
import com.omni.booking.validation.BookingValidator;
import com.omni.booking.validation.ValidationScenario;
import com.omni.common.core.mq.ReliableMessageRelay;
import com.omni.common.core.result.BusinessException;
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
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 单条航段批复独立事务 Bean（支撑页面批量容忍模式 REQUIRES_NEW 与审批回调原子模式）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class SingleApproveTxService {

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgHistoryMapper historyMapper;
    private final BookingValidator bookingValidator;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;

    /** 页面批量批复使用：单条独立 REQUIRES_NEW 事务，失败仅回滚当前条 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public BookingWorkbenchDtos.ApproveItemResult approveOneRequiresNew(
            BookingWorkbenchDtos.ApproveSegmentItem item,
            Predicate<BookingValidationHandler> skipRule) {
        return approveOneInCurrentTx(item, skipRule);
    }

    /** 审批回调或单笔批复使用：参与外层事务，任一条失败整体回滚 */
    public BookingWorkbenchDtos.ApproveItemResult approveOneInCurrentTx(
            BookingWorkbenchDtos.ApproveSegmentItem item,
            Predicate<BookingValidationHandler> skipRule) {
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Long tenantId = identity.tenantId();
        BkgSegment seg = segmentMapper.selectById(item.getSegmentId());
        BkgReservation res = seg != null ? reservationMapper.selectById(seg.getResId()) : null;

        BookingValidationContext ctx = BookingValidationContext.builder()
                .tenantId(tenantId)
                .userId(identity.userId())
                .username(identity.username())
                .existingReservation(res)
                .targetSegment(seg)
                .targetStatus(item.getTargetStatus())
                .targetBlnUld(item.getBlnUld())
                .build();
        bookingValidator.validate(ValidationScenario.APPROVE, ctx, skipRule);
        if (seg == null) {
            throw new BusinessException(404, "订舱航段不存在");
        }

        String oldStatus = seg.getStatus();
        String newStatus = item.getTargetStatus().trim().toUpperCase(Locale.ROOT);
        BigDecimal oldCfmWeight = "SS".equals(oldStatus) && seg.getCfmWeight() != null ? seg.getCfmWeight() : BigDecimal.ZERO;

        seg.setStatus(newStatus);
        if ("SS".equals(newStatus)) {
            seg.setCfmPieces(item.getCfmPieces() != null ? item.getCfmPieces() : seg.getReqPieces());
            seg.setCfmWeight(scale3(item.getCfmWeight() != null ? item.getCfmWeight() : seg.getReqWeight()));
            seg.setCfmChargeWeight(scale3(item.getCfmChargeWeight() != null ? item.getCfmChargeWeight() : seg.getReqChargeWeight()));
            seg.setCfmVolume(scale3(item.getCfmVolume() != null ? item.getCfmVolume() : seg.getReqVolume()));
            if (item.getUdp() != null) {
                seg.setUdp(item.getUdp());
            }
            if (item.getMdp() != null) {
                seg.setMdp(item.getMdp());
            }
            if (item.getLdp() != null) {
                seg.setLdp(item.getLdp());
            }
            if (item.getLdc() != null) {
                seg.setLdc(item.getLdc());
            }
            if (item.getAllocatePriorityLevel() != null) {
                seg.setAllocatePriorityLevel(item.getAllocatePriorityLevel());
            }
            if (item.getGroupAgent() != null) {
                seg.setGroupAgent(item.getGroupAgent());
            }
            if (item.getReqUld() != null) {
                seg.setReqUldJson(toJson(item.getReqUld()));
            }
            if (item.getBlnUld() != null) {
                seg.setBlnUldJson(toJson(item.getBlnUld()));
            } else if (!StringUtils.hasText(seg.getBlnUldJson()) && StringUtils.hasText(seg.getReqUldJson())) {
                // 批复 SS 且未显式填结算板箱时自动回填申请板箱
                seg.setBlnUldJson(seg.getReqUldJson());
            }
            // 子段不篡改父结算航班与主单 limitFlag
            if (seg.getParentSegmentId() == null) {
                seg.setAccFlightNo(StringUtils.hasText(item.getAccFlightNo())
                        ? item.getAccFlightNo().trim() : seg.getCarrierCode() + seg.getFlightNo());
                seg.setAccFlightDate(item.getAccFlightDate() != null ? item.getAccFlightDate() : seg.getFlightDate());
            } else if (!StringUtils.hasText(seg.getAccFlightNo())) {
                seg.setAccFlightNo(seg.getCarrierCode() + seg.getFlightNo());
                seg.setAccFlightDate(seg.getFlightDate());
            }
            if (item.getSegRemarks() != null) {
                seg.setSegRemarks(item.getSegRemarks());
            }
            if (item.getUldRemarks() != null) {
                seg.setUldRemarks(item.getUldRemarks());
            }
            if (item.getAllocateRemarks() != null) {
                seg.setAllocateRemarks(item.getAllocateRemarks());
            }
            if ("Y".equals(seg.getAutoConfirm())) {
                seg.setAutoConfirm("M");
            }
            segmentMapper.updateById(seg);

            if (seg.getParentSegmentId() == null && (item.getLimitFlag() != null || item.getRemarks() != null)) {
                if (item.getLimitFlag() != null) {
                    res.setLimitFlag(item.getLimitFlag());
                }
                if (item.getRemarks() != null) {
                    res.setRemarks(item.getRemarks());
                }
                reservationMapper.updateById(res);
            }
        } else {
            seg.setCfmPieces(null);
            seg.setCfmWeight(null);
            seg.setCfmChargeWeight(null);
            seg.setCfmVolume(null);
            seg.setEstPullWeight(null);
            seg.setEstPullFee(null);
            if (item.getSegRemarks() != null) {
                seg.setSegRemarks(item.getSegRemarks());
            }
            if ("Y".equals(seg.getAutoConfirm())) {
                seg.setAutoConfirm("M");
            }
            segmentMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BkgSegment>()
                    .eq(BkgSegment::getId, seg.getId())
                    .set(BkgSegment::getStatus, newStatus)
                    .set(BkgSegment::getCfmPieces, null)
                    .set(BkgSegment::getCfmWeight, null)
                    .set(BkgSegment::getCfmChargeWeight, null)
                    .set(BkgSegment::getCfmVolume, null)
                    .set(BkgSegment::getEstPullWeight, null)
                    .set(BkgSegment::getEstPullFee, null)
                    .set(BkgSegment::getAutoConfirm, seg.getAutoConfirm())
                    .set(item.getSegRemarks() != null, BkgSegment::getSegRemarks, item.getSegRemarks()));
        }

        // 1. 子航段批复回算父航段 ARR_*
        if (seg.getParentSegmentId() != null) {
            recalculateParentArrival(seg.getParentSegmentId());
        }

        // 2. 无运单父航段级联子航段
        if (!StringUtils.hasText(res.getAwbNo())) {
            cascadeParentApproveToChildren(tenantId, seg, oldStatus, newStatus, identity.username());
        }

        // 3. 记录历史 + 同事务发送 Outbox 事件（含考核量差值）
        BigDecimal newCfmWeight = "SS".equals(newStatus) && seg.getCfmWeight() != null ? seg.getCfmWeight() : BigDecimal.ZERO;
        BigDecimal deltaWeight = newCfmWeight.subtract(oldCfmWeight);
        recordHistory(tenantId, res.getId(), seg.getId(), "APPROVE_" + newStatus, seg, identity.username());
        sendApproveEvent(tenantId, res, seg, newStatus, deltaWeight);

        return new BookingWorkbenchDtos.ApproveItemResult(seg.getId(), true, newStatus, null);
    }

    /** 根据所有 SS 子航段实时重算父航段的 ARR_* 分配汇总 */
    public void recalculateParentArrival(Long parentSegmentId) {
        if (parentSegmentId == null) {
            return;
        }
        BkgSegment parent = segmentMapper.selectById(parentSegmentId);
        if (parent == null) {
            return;
        }
        List<BkgSegment> ssChildren = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getParentSegmentId, parentSegmentId)
                .eq(BkgSegment::getStatus, "SS"));
        int arrPcs = 0;
        BigDecimal arrW = BigDecimal.ZERO;
        BigDecimal arrCw = BigDecimal.ZERO;
        BigDecimal arrV = BigDecimal.ZERO;
        for (BkgSegment c : ssChildren) {
            arrPcs += c.getCfmPieces() != null ? c.getCfmPieces() : 0;
            arrW = arrW.add(c.getCfmWeight() != null ? c.getCfmWeight() : BigDecimal.ZERO);
            arrCw = arrCw.add(c.getCfmChargeWeight() != null ? c.getCfmChargeWeight() : BigDecimal.ZERO);
            arrV = arrV.add(c.getCfmVolume() != null ? c.getCfmVolume() : BigDecimal.ZERO);
        }
        parent.setArrPieces(arrPcs);
        parent.setArrWeight(scale3(arrW));
        parent.setArrChargeWeight(scale3(arrCw));
        parent.setArrVolume(scale3(arrV));
        segmentMapper.updateById(parent);
    }

    private void cascadeParentApproveToChildren(Long tenantId, BkgSegment parentSeg,
                                                String oldStatus, String newStatus, String operator) {
        List<BkgSegment> children = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getParentSegmentId, parentSeg.getId()));
        if (children.isEmpty()) {
            return;
        }

        // 父航段 SS -> 非 SS：级联全部子段变 UU（清空确认量与预估拉货，逐子票发事件）
        if ("SS".equals(oldStatus) && !"SS".equals(newStatus)) {
            for (BkgSegment child : children) {
                BigDecimal childOldCfm = "SS".equals(child.getStatus()) && child.getCfmWeight() != null
                        ? child.getCfmWeight() : BigDecimal.ZERO;
                child.setStatus("UU");
                child.setCfmPieces(null);
                child.setCfmWeight(null);
                child.setCfmChargeWeight(null);
                child.setCfmVolume(null);
                child.setEstPullWeight(null);
                child.setEstPullFee(null);
                segmentMapper.updateById(child);

                BkgReservation childRes = reservationMapper.selectById(child.getResId());
                if (childRes != null) {
                    recordHistory(tenantId, childRes.getId(), child.getId(), "CASCADE_UU", child, operator);
                    sendApproveEvent(tenantId, childRes, child, "UU", childOldCfm.negate());
                }
            }
            recalculateParentArrival(parentSeg.getId());
        } else if ("UU".equals(oldStatus) && !"UU".equals(newStatus)) {
            // 父航段 UU -> 非 UU：级联子段变 NN
            for (BkgSegment child : children) {
                if ("UU".equals(child.getStatus())) {
                    child.setStatus("NN");
                    segmentMapper.updateById(child);
                }
            }
        } else if ("SS".equals(newStatus) && parentSeg.getEstPullWeight() != null
                && parentSeg.getCfmWeight() != null && parentSeg.getCfmWeight().compareTo(BigDecimal.ZERO) > 0) {
            // 父航段 SS 确认重变化，按比例重算 SS 子段预估拉货重与拉货费
            for (BkgSegment child : children) {
                if ("SS".equals(child.getStatus()) && child.getCfmWeight() != null) {
                    BigDecimal ratio = child.getCfmWeight().divide(parentSeg.getCfmWeight(), 6, RoundingMode.HALF_UP);
                    BigDecimal estW = parentSeg.getEstPullWeight().multiply(ratio).setScale(3, RoundingMode.HALF_UP);
                    child.setEstPullWeight(estW);
                    if (child.getPrice() != null) {
                        child.setEstPullFee(estW.multiply(child.getPrice()).setScale(4, RoundingMode.HALF_UP));
                    } else if (parentSeg.getEstPullFee() != null) {
                        child.setEstPullFee(parentSeg.getEstPullFee().multiply(ratio).setScale(4, RoundingMode.HALF_UP));
                    }
                    segmentMapper.updateById(child);
                }
            }
        }
    }

    private void recordHistory(Long tenantId, Long resId, Long segId, String action, Object snapshot, String operator) {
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

    private void sendApproveEvent(Long tenantId, BkgReservation res, BkgSegment seg, String status, BigDecimal deltaWeight) {
        String eventId = "bkg-apr-" + UUID.randomUUID().toString().replace("-", "");
        BookingCoreDtos.BookingDomainEvent evt = new BookingCoreDtos.BookingDomainEvent();
        evt.setEventId(eventId);
        evt.setEventType("booking.approved.v1");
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
        evt.setSalesPolicyCode(seg.getSalesPolicyCode());
        evt.setProductCode(res.getProductCode());
        evt.setCommodityCode(res.getCommodityCode());
        evt.setSphcd(res.getSphcd());
        evt.setFlightDate(seg.getFlightDate());
        evt.setFlightNo(seg.getCarrierCode() + seg.getFlightNo());
        evt.setDeltaWeight(deltaWeight);
        evt.setAction("APPROVE_" + status);
        reliableMessageRelay.send(BookingServiceImpl.BOOKING_DOMAIN_BINDING, evt, tenantId, eventId);
    }

    private BigDecimal scale3(BigDecimal v) {
        return v != null ? v.setScale(3, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP);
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
}
