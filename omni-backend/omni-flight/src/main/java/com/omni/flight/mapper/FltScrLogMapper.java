package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltScrLog;
import org.apache.ibatis.annotations.Mapper;

/** IATA 时刻报文日志 Mapper。 */
@Mapper
public interface FltScrLogMapper extends BaseMapper<FltScrLog> {
}
