package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.RateEstimateService;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 独立订舱运价试算、父子累加计费重聚合与拉货费重算服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RateEstimateServiceImpl implements RateEstimateService {

    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final PricingInternalClient pricingInternalClient;

    /** {@inheritDoc} */
    @Override
    public BigDecimal calculateAddUpWeight(BkgReservation res) {
        if (res == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal selfCw = safeZero(res.getChargeWeight());

        // 情况 1：无转有子票 -> 兄弟 SS 子票之和 + 本票计费重
        if (res.getParentResId() != null) {
            List<BkgReservation> siblings = reservationMapper.selectList(new LambdaQueryWrapper<BkgReservation>()
                    .eq(BkgReservation::getParentResId, res.getParentResId()));
            BigDecimal sum = selfCw;
            for (BkgReservation sib : siblings) {
                if (Objects.equals(sib.getId(), res.getId())) {
                    continue;
                }
                if (hasConfirmedSegment(sib.getId())) {
                    sum = sum.add(safeZero(sib.getChargeWeight()));
                }
            }
            return sum.setScale(3, RoundingMode.HALF_UP);
        }

        // 情况 2：无运单父票 -> max(父票计费重, 所有 SS 子票计费重之和)
        if (!StringUtils.hasText(res.getAwbNo())) {
            List<BkgReservation> children = reservationMapper.selectList(new LambdaQueryWrapper<BkgReservation>()
                    .eq(BkgReservation::getParentResId, res.getId()));
            BigDecimal childSum = BigDecimal.ZERO;
            for (BkgReservation c : children) {
                if (hasConfirmedSegment(c.getId())) {
                    childSum = childSum.add(safeZero(c.getChargeWeight()));
                }
            }
            return selfCw.max(childSum).setScale(3, RoundingMode.HALF_UP);
        }

        // 情况 3：独立有运单
        return selfCw.setScale(3, RoundingMode.HALF_UP);
    }

    /** {@inheritDoc} */
    @Override
    public InternalServiceContracts.RateCalcResult calculateRate(Long tenantId, BkgReservation res, List<BkgSegment> segs) {
        if (res == null) {
            return null;
        }
        try {
            InternalServiceContracts.RateCalcQuery query = new InternalServiceContracts.RateCalcQuery();
            query.setTenantId(tenantId);
            query.setOrigin(res.getOrigin());
            query.setDest(res.getDest());
            query.setDi(res.getDi());
            query.setSalesPolicyCode(res.getSalesPolicyCode());
            query.setAgentSixCode(StringUtils.hasText(res.getAccAgentCode())
                    ? res.getAccAgentCode() : res.getOwnParticipantCode());
            query.setVipCode(res.getVipParticipantCode());
            query.setProductCode(res.getProductCode());
            query.setCommodityCode(res.getCommodityCode());
            query.setSplCode(res.getSphcd());
            query.setGrossWeight(safeZero(res.getWeight()).toPlainString());
            query.setVolume(safeZero(res.getVolume()).toPlainString());
            query.setChargeWeight(safeZero(res.getChargeWeight()).toPlainString());
            query.setAddUpWeight(calculateAddUpWeight(res).toPlainString());

            if (segs != null && !segs.isEmpty()) {
                List<BkgSegment> activeSegs = segs.stream()
                        .filter(s -> !"UU".equalsIgnoreCase(s.getStatus()))
                        .toList();
                List<BkgSegment> useSegs = activeSegs.isEmpty() ? segs : activeSegs;
                query.setFlightDate(useSegs.getFirst().getFlightDate());
                List<InternalServiceContracts.SegmentShareInput> inputs = new ArrayList<>();
                for (BkgSegment s : useSegs) {
                    InternalServiceContracts.SegmentShareInput in = new InternalServiceContracts.SegmentShareInput();
                    in.setSegmentId(s.getId());
                    in.setDepAirportCode(s.getDepAirportCode());
                    in.setArrAirportCode(s.getArrAirportCode());
                    in.setDistanceWeight(1);
                    inputs.add(in);
                }
                query.setSegments(inputs);
            }

            R<InternalServiceContracts.RateCalcResult> resp = pricingInternalClient.calculateRate(tenantId, query);
            return (resp != null && resp.getCode() == 200) ? resp.getData() : null;
        } catch (Exception ex) {
            log.warn("订舱运价试算降级返回空: resId={}, err={}", res.getId(), ex.getMessage());
            return null;
        }
    }

    /** {@inheritDoc} */
    @Override
    public InternalServiceContracts.RateCalcResult decideRate(Long tenantId, BkgReservation res, List<BkgSegment> segs) {
        InternalServiceContracts.RateCalcResult rate = calculateRate(tenantId, res, segs);
        if (rate == null || !rate.isHasValidRate()) {
            return rate;
        }
        if (StringUtils.hasText(rate.getUnitPrice())) {
            res.setRatePrice(new BigDecimal(rate.getUnitPrice()).setScale(4, RoundingMode.HALF_UP));
        }
        if (StringUtils.hasText(rate.getTotalCharge())) {
            res.setFee(new BigDecimal(rate.getTotalCharge()).setScale(4, RoundingMode.HALF_UP));
        }
        reservationMapper.updateById(res);

        if (rate.getCostSegmentInfos() != null && segs != null) {
            Map<Long, BkgSegment> segMap = segs.stream()
                    .filter(s -> s.getId() != null)
                    .collect(Collectors.toMap(BkgSegment::getId, Function.identity(), (a, b) -> a));
            for (InternalServiceContracts.SegmentCostInfo info : rate.getCostSegmentInfos()) {
                BkgSegment target = segMap.get(info.getSegmentId());
                if (target != null) {
                    BigDecimal segPrice = StringUtils.hasText(info.getSegmentPrice())
                            ? new BigDecimal(info.getSegmentPrice()).setScale(4, RoundingMode.HALF_UP) : null;
                    BigDecimal segFee = StringUtils.hasText(info.getSegmentFee())
                            ? new BigDecimal(info.getSegmentFee()).setScale(4, RoundingMode.HALF_UP) : null;
                    BigDecimal shareRate = StringUtils.hasText(info.getShareRate())
                            ? new BigDecimal(info.getShareRate()).setScale(4, RoundingMode.HALF_UP) : null;
                    target.setPrice(segPrice);
                    target.setFee(segFee);
                    target.setShareRate(shareRate);
                    // 同步重算 SS 航段预估拉货费 estPullFee = estPullWeight * price
                    if ("SS".equals(target.getStatus()) && target.getEstPullWeight() != null && segPrice != null) {
                        target.setEstPullFee(target.getEstPullWeight().multiply(segPrice).setScale(4, RoundingMode.HALF_UP));
                    }
                    segmentMapper.updateById(target);
                }
            }
        }
        return rate;
    }

    private boolean hasConfirmedSegment(Long resId) {
        Long cnt = segmentMapper.selectCount(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getResId, resId)
                .eq(BkgSegment::getStatus, "SS"));
        return cnt != null && cnt > 0;
    }

    private BigDecimal safeZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
