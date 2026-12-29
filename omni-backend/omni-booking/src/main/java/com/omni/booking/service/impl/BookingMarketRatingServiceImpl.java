package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.omni.booking.client.CrmRatingInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.BookingMarketRatingService;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 独立订舱市场客户评级服务实现（按 depAirportCode 请求内缓存 + 修改未命中显式置空）。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingMarketRatingServiceImpl implements BookingMarketRatingService {

    private final CrmRatingInternalClient crmRatingInternalClient;
    private final BkgSegmentMapper segmentMapper;

    /** {@inheritDoc} */
    @Override
    public void refreshCustomerRatings(Long tenantId, BkgReservation res, List<BkgSegment> segs, boolean isUpdate) {
        if (res == null || segs == null || segs.isEmpty()) {
            return;
        }
        String agentSix = StringUtils.hasText(res.getAccAgentCode())
                ? res.getAccAgentCode().trim() : res.getOwnParticipantCode();
        if (!StringUtils.hasText(agentSix)) {
            return;
        }

        // 请求内按起飞站缓存，避免同站多段重复 RPC
        Map<String, InternalServiceContracts.CustomerRatingDTO> depCache = new HashMap<>();

        for (BkgSegment seg : segs) {
            String dep = seg.getDepAirportCode();
            InternalServiceContracts.CustomerRatingDTO rating;
            if (depCache.containsKey(dep)) {
                rating = depCache.get(dep);
            } else {
                rating = querySafely(tenantId, agentSix, dep, res.getDi());
                depCache.put(dep, rating);
            }

            if (rating != null && rating.isMatched() && StringUtils.hasText(rating.getRatingResult())) {
                seg.setRatingResult(rating.getRatingResult());
                seg.setRatingScore(rating.getRatingScore());
                segmentMapper.updateById(seg);
            } else if (isUpdate) {
                // 修改场景未命中新评级时必须显式清空旧评级（绕开 updateById null 忽略）
                seg.setRatingResult(null);
                seg.setRatingScore(null);
                segmentMapper.update(null, new UpdateWrapper<BkgSegment>()
                        .eq("id", seg.getId())
                        .set("rating_result", null)
                        .set("rating_score", null));
            }
        }
    }

    private InternalServiceContracts.CustomerRatingDTO querySafely(Long tenantId, String agentSix, String dep, String di) {
        try {
            R<InternalServiceContracts.CustomerRatingDTO> resp =
                    crmRatingInternalClient.queryRating(tenantId, tenantId, agentSix, dep, di);
            return (resp != null && resp.getCode() == 200) ? resp.getData() : null;
        } catch (Exception ex) {
            log.warn("客户评级查询降级: agent={}, dep={}, err={}", agentSix, dep, ex.getMessage());
            return null;
        }
    }
}
