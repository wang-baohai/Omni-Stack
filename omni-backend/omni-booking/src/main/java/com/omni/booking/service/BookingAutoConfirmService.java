package com.omni.booking.service;

import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;

/**
 * 订舱自动批复引擎接口。
 *
 * @author Omni-Stack Team
 */
public interface BookingAutoConfirmService {

    /**
     * 尝试对单个航段执行自动批复；命中时就地更新航段为 SS 及确认字段。
     *
     * @param reservation 订舱主表
     * @param segment     待评估航段
     * @return {@code true} 表示命中自动批复并置为 SS
     */
    boolean tryAutoConfirm(BkgReservation reservation, BkgSegment segment);
}
