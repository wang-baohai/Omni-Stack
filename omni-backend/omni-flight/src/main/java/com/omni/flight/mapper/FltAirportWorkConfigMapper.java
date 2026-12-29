package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltAirportWorkConfig;
import org.apache.ibatis.annotations.Mapper;

/** 机场宵禁与作业时间窗 Mapper。 */
@Mapper
public interface FltAirportWorkConfigMapper extends BaseMapper<FltAirportWorkConfig> {
}
