package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltAirport;
import org.apache.ibatis.annotations.Mapper;

/**
 * 机场主数据 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltAirportMapper extends BaseMapper<FltAirport> {
}
