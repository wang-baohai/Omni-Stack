package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltSeasonFlightTime;
import org.apache.ibatis.annotations.Mapper;

/** 国内航班时刻主表 Mapper。 */
@Mapper
public interface FltSeasonFlightTimeMapper extends BaseMapper<FltSeasonFlightTime> {
}
