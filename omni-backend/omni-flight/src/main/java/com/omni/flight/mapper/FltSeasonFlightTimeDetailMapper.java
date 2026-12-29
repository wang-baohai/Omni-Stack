package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltSeasonFlightTimeDetail;
import org.apache.ibatis.annotations.Mapper;

/** 国内航班时刻明细 Mapper。 */
@Mapper
public interface FltSeasonFlightTimeDetailMapper extends BaseMapper<FltSeasonFlightTimeDetail> {
}
