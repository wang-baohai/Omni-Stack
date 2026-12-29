package com.omni.crm.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.crm.entity.CrmCustomerRating;
import com.omni.crm.mapper.CrmCustomerRatingMapper;
import com.omni.crm.service.CrmCustomerRatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * 市场部客户评级服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class CrmCustomerRatingServiceImpl implements CrmCustomerRatingService {

    private final CrmCustomerRatingMapper customerRatingMapper;

    /** {@inheritDoc} */
    @Override
    public RatingResult queryRating(String agentSixCode, String stationCode, String di) {
        String agent = agentSixCode.trim().toUpperCase(Locale.ROOT);
        String station = stationCode.trim().toUpperCase(Locale.ROOT);
        String normDi = di.trim().toUpperCase(Locale.ROOT);

        CrmCustomerRating rating = customerRatingMapper.selectOne(new LambdaQueryWrapper<CrmCustomerRating>()
                .eq(CrmCustomerRating::getAgentSixCode, agent)
                .eq(CrmCustomerRating::getStationCode, station)
                .eq(CrmCustomerRating::getDi, normDi)
                .eq(CrmCustomerRating::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (rating == null) {
            return new RatingResult(agent, station, normDi, "B", "80.0", false);
        }
        return new RatingResult(agent, station, normDi, rating.getRatingResult(), rating.getRatingScore(), true);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CrmCustomerRating upsertRating(String agentSixCode, String stationCode, String di,
                                          String ratingResult, String ratingScore) {
        String agent = agentSixCode.trim().toUpperCase(Locale.ROOT);
        String station = stationCode.trim().toUpperCase(Locale.ROOT);
        String normDi = di.trim().toUpperCase(Locale.ROOT);

        CrmCustomerRating existing = customerRatingMapper.selectOne(new LambdaQueryWrapper<CrmCustomerRating>()
                .eq(CrmCustomerRating::getAgentSixCode, agent)
                .eq(CrmCustomerRating::getStationCode, station)
                .eq(CrmCustomerRating::getDi, normDi)
                .last("LIMIT 1"));
        if (existing != null) {
            existing.setRatingResult(ratingResult.trim().toUpperCase(Locale.ROOT));
            existing.setRatingScore(ratingScore.trim());
            existing.setStatus("ACTIVE");
            customerRatingMapper.updateById(existing);
            return existing;
        }
        CrmCustomerRating entity = new CrmCustomerRating();
        entity.setTenantId(ServiceIdentityContext.requireTenantId());
        entity.setAgentSixCode(agent);
        entity.setStationCode(station);
        entity.setDi(normDi);
        entity.setRatingResult(ratingResult.trim().toUpperCase(Locale.ROOT));
        entity.setRatingScore(ratingScore.trim());
        entity.setStatus("ACTIVE");
        customerRatingMapper.insert(entity);
        return entity;
    }
}
