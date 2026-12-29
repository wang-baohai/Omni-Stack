package com.omni.crm.service;

import com.omni.crm.entity.CrmCustomerRating;

/**
 * 市场部客户评级服务接口。
 *
 * @author Omni-Stack Team
 */
public interface CrmCustomerRatingService {

    /**
     * 按代理六字码、航站与国际国内属性查询客户评级；未命中时返回默认 B/80.0。
     *
     * @param agentSixCode 代理六字码
     * @param stationCode  航站三字码
     * @param di           国内 D / 国际 I
     * @return 客户评级结果
     */
    RatingResult queryRating(String agentSixCode, String stationCode, String di);

    /** 保存或更新客户评级 */
    CrmCustomerRating upsertRating(String agentSixCode, String stationCode, String di,
                                   String ratingResult, String ratingScore);

    /** 客户评级返回视图 */
    record RatingResult(
            String agentSixCode,
            String stationCode,
            String di,
            String ratingResult,
            String ratingScore,
            boolean matched) {
    }
}
