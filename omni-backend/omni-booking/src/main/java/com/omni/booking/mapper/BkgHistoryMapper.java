package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgHistory;
import org.apache.ibatis.annotations.Mapper;

/** 订舱历史流水表 Mapper。 */
@Mapper
public interface BkgHistoryMapper extends BaseMapper<BkgHistory> {
}
