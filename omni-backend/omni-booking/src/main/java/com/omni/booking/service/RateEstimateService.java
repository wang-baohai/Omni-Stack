package com.omni.booking.service;

import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;

import java.math.BigDecimal;
import java.util.List;

/**
 * 独立订舱运价试算、父子累加计费重聚合与拉货费重算服务接口。
 *
 * @author Omni-Stack Team
 */
public interface RateEstimateService {

    /**
     * 计算用于阶梯运价档位判定的累加计费重：
     * <ul>
     *   <li>无转有子票：汇总所有兄弟 SS 子票计费重 + 本票计费重；</li>
     *   <li>无运单父票：取 {@code max(父票自身计费重, 所有 SS 子票计费重之和)}；</li>
     *   <li>独立有运单：取本票计费重。</li>
     * </ul>
     */
    BigDecimal calculateAddUpWeight(BkgReservation res);

    /**
     * 同步试算订舱运价（不落库，供详情、AWB 试算、无转有预加载展示）。
     */
    InternalServiceContracts.RateCalcResult calculateRate(Long tenantId, BkgReservation res, List<BkgSegment> segs);

    /**
     * 异步/提交后回写主单及各航段单价、费用、分摊比，并同步重算所有 SS 航段 {@code estPullFee = estPullWeight × price}。
     */
    InternalServiceContracts.RateCalcResult decideRate(Long tenantId, BkgReservation res, List<BkgSegment> segs);
}
