package com.omni.booking.service;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgConfigFlag;

import java.util.List;

/**
 * 订舱业务运行开关服务接口（带 Redis 缓存与写入失效）。
 *
 * @author Omni-Stack Team
 */
public interface BookingConfigFlagService {

    /** 查询当前租户全部业务开关 */
    List<BkgConfigFlag> listFlags();

    /** 判断指定开关是否启用（默认 false） */
    boolean isEnabled(String flagKey);

    /** 切换指定开关状态并主动删除 Redis 缓存 */
    BkgConfigFlag toggleFlag(BookingSpaceDtos.ConfigFlagToggleRequest request);
}
