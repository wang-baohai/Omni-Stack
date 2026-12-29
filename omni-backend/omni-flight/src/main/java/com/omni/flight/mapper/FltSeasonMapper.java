package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltSeason;
import org.apache.ibatis.annotations.Mapper;

/** IATA 航季主表 Mapper。 */
@Mapper
public interface FltSeasonMapper extends BaseMapper<FltSeason> {
}
