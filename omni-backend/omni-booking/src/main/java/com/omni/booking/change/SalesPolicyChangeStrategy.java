package com.omni.booking.change;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.impl.BookingServiceImpl;
import com.omni.booking.validation.BookingValidationHandler;
import com.omni.common.core.mq.ReliableMessageRelay;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 销售政策变更策略（SALES_POLICY，支持统一变更或异构多航段明细列表、主单 segment_id=NULL 与异步算价事件触发）。
 *
 * @author Omni-Stack Team
 */
@Component
@RequiredArgsConstructor
public class SalesPolicyChangeStrategy implements BookingChangeStrategy {

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final ReliableMessageRelay reliableMessageRelay;
    private final ObjectMapper objectMapper;

    @Override
    public String changeType() {
        return BookingChangeDtos.TYPE_SALES_POLICY;
    }

    @Override
    public boolean forceNullHeaderSegmentId() {
        return true;
    }

    @Override
    public List<BkgChangeDetail> buildDetails(Long tenantId, BkgReservation res,
                                              List<BkgSegment> affectedSegs,
                                              BookingChangeDtos.SubmitChangeRequest req) {
        List<BkgChangeDetail> list = new ArrayList<>();
        if (StringUtils.hasText(req.getNewSalesPolicyCode())
                && !sameTrim(req.getNewSalesPolicyCode(), res.getSalesPolicyCode())) {
            list.add(detail(tenantId, res.getId(), null, "salesPolicyCode",
                    res.getSalesPolicyCode(), req.getNewSalesPolicyCode().trim().toUpperCase(Locale.ROOT)));
        }
        if (req.getNewLimitFlag() != null && !sameTrim(req.getNewLimitFlag(), res.getLimitFlag())) {
            list.add(detail(tenantId, res.getId(), null, "limitFlag",
                    res.getLimitFlag(), req.getNewLimitFlag().trim()));
        }

        // 支持异构多航段政策明细（segmentSalesPolicyItems）
        if (req.getSegmentSalesPolicyItems() != null && !req.getSegmentSalesPolicyItems().isEmpty()) {
            Map<Long, BkgSegment> segMap = affectedSegs.stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));
            for (BookingChangeDtos.SegmentSalesPolicyChangeItem item : req.getSegmentSalesPolicyItems()) {
                BkgSegment s = segMap.get(item.getSegmentId());
                if (s == null) {
                    continue;
                }
                if (StringUtils.hasText(item.getSalesPolicyCode())
                        && !sameTrim(item.getSalesPolicyCode(), s.getSalesPolicyCode())) {
                    list.add(detail(tenantId, res.getId(), s.getId(), "salesPolicyCode",
                            s.getSalesPolicyCode(), item.getSalesPolicyCode().trim().toUpperCase(Locale.ROOT)));
                }
                if (item.getReqUld() != null) {
                    String j = toJson(item.getReqUld());
                    if (!Objects.equals(j, s.getReqUldJson())) {
                        list.add(detail(tenantId, res.getId(), s.getId(), "reqUld", s.getReqUldJson(), j));
                    }
                }
                if (item.getBlnUld() != null) {
                    String j = toJson(item.getBlnUld());
                    if (!Objects.equals(j, s.getBlnUldJson())) {
                        list.add(detail(tenantId, res.getId(), s.getId(), "blnUld", s.getBlnUldJson(), j));
                    }
                }
            }
            return list;
        }

        for (BkgSegment s : affectedSegs) {
            if (StringUtils.hasText(req.getNewSalesPolicyCode())
                    && !sameTrim(req.getNewSalesPolicyCode(), s.getSalesPolicyCode())) {
                list.add(detail(tenantId, res.getId(), s.getId(), "salesPolicyCode",
                        s.getSalesPolicyCode(), req.getNewSalesPolicyCode().trim().toUpperCase(Locale.ROOT)));
            }
            if (req.getNewBlnUld() != null) {
                String newUldJson = toJson(req.getNewBlnUld());
                if (!Objects.equals(newUldJson, s.getBlnUldJson())) {
                    list.add(detail(tenantId, res.getId(), s.getId(), "blnUld", s.getBlnUldJson(), newUldJson));
                }
            }
        }
        return list;
    }

    @Override
    public void execute(Long tenantId, BkgReservation res, List<BkgSegment> targetSegs,
                        BookingChangeDtos.SubmitChangeRequest req,
                        Predicate<BookingValidationHandler> skipRule) {
        if (StringUtils.hasText(req.getNewSalesPolicyCode())) {
            res.setSalesPolicyCode(req.getNewSalesPolicyCode().trim().toUpperCase(Locale.ROOT));
        }
        if (req.getNewLimitFlag() != null) {
            res.setLimitFlag(req.getNewLimitFlag());
        }
        reservationMapper.updateById(res);

        if (req.getSegmentSalesPolicyItems() != null && !req.getSegmentSalesPolicyItems().isEmpty()) {
            Map<Long, BkgSegment> segMap = targetSegs.stream()
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));
            for (BookingChangeDtos.SegmentSalesPolicyChangeItem item : req.getSegmentSalesPolicyItems()) {
                BkgSegment s = segMap.get(item.getSegmentId());
                if (s == null) {
                    continue;
                }
                if (StringUtils.hasText(item.getSalesPolicyCode())) {
                    s.setSalesPolicyCode(item.getSalesPolicyCode().trim().toUpperCase(Locale.ROOT));
                }
                if (item.getReqUld() != null) {
                    s.setReqUldJson(toJson(item.getReqUld()));
                }
                if (item.getBlnUld() != null) {
                    s.setBlnUldJson(toJson(item.getBlnUld()));
                }
                segmentMapper.updateById(s);
            }
        } else {
            for (BkgSegment s : targetSegs) {
                if (StringUtils.hasText(req.getNewSalesPolicyCode())) {
                    s.setSalesPolicyCode(req.getNewSalesPolicyCode().trim().toUpperCase(Locale.ROOT));
                }
                if (req.getNewBlnUld() != null) {
                    s.setBlnUldJson(toJson(req.getNewBlnUld()));
                }
                segmentMapper.updateById(s);
            }
        }

        // 发布销售政策变更领域事件触发异步运价重算
        if (reliableMessageRelay != null) {
            String eventId = "bkg-sp-" + UUID.randomUUID().toString().replace("-", "");
            BookingCoreDtos.BookingDomainEvent evt = new BookingCoreDtos.BookingDomainEvent();
            evt.setEventId(eventId);
            evt.setEventType("booking.sales-policy.changed.v1");
            evt.setTenantId(tenantId);
            evt.setResId(res.getId());
            evt.setReservationNo(res.getReservationNo());
            evt.setAwbPrefix(res.getAwbPrefix());
            evt.setAwbNo(res.getAwbNo());
            evt.setOwnParticipantCode(res.getOwnParticipantCode());
            evt.setAccAgentCode(res.getAccAgentCode());
            evt.setOrigin(res.getOrigin());
            evt.setDest(res.getDest());
            evt.setDi(res.getDi());
            evt.setSalesPolicyCode(res.getSalesPolicyCode());
            evt.setDeltaWeight(BigDecimal.ZERO);
            evt.setAction("SALES_POLICY_CHANGE");
            reliableMessageRelay.send(BookingServiceImpl.BOOKING_DOMAIN_BINDING, evt, tenantId, eventId);
        }
    }

    private BkgChangeDetail detail(Long tenantId, Long resId, Long segId, String field, String oldVal, String newVal) {
        BkgChangeDetail d = new BkgChangeDetail();
        d.setTenantId(tenantId);
        d.setResId(resId);
        d.setSegmentId(segId);
        d.setFieldName(field);
        d.setOldValue(oldVal);
        d.setNewValue(newVal);
        return d;
    }

    private boolean sameTrim(String a, String b) {
        return (a == null ? "" : a.trim()).equals(b == null ? "" : b.trim());
    }

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (Exception e) {
            return String.valueOf(o);
        }
    }
}
