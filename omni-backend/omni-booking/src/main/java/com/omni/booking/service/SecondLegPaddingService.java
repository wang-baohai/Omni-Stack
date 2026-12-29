package com.omni.booking.service;

import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;

import java.util.List;

/**
 * 二程卡班（RFS）自动补订服务接口。
 *
 * @author Omni-Stack Team
 */
public interface SecondLegPaddingService {

    /**
     * 检查并按需自动补订二程 RFS 卡班航段（仅限有运单号且存在未订中转→目的段且命中 RFS 航线配置）。
     *
     * @param reservation 订舱主表
     * @param segments    当前有效航段列表
     * @return 新补订的 RFS 航段（未触发补订返回 {@code null}）
     */
    BkgSegment padIfNeeded(BkgReservation reservation, List<BkgSegment> segments);
}
