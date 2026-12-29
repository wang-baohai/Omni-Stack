package com.omni.booking.service;

import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;

import java.util.List;

/**
 * 独立订舱市场客户评级服务接口（请求内按起飞站缓存 + 修改未命中显式清空）。
 *
 * @author Omni-Stack Team
 */
public interface BookingMarketRatingService {

    /**
     * 刷新订舱各航段客户评级结果。
     *
     * @param tenantId 租户 ID
     * @param res      订舱主表
     * @param segs     航段列表
     * @param isUpdate 是否为修改触发（修改未命中新评级时必须显式清空旧 ratingResult/ratingScore）
     */
    void refreshCustomerRatings(Long tenantId, BkgReservation res, List<BkgSegment> segs, boolean isUpdate);
}
