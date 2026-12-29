package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltDynamicFlight;
import org.apache.ibatis.annotations.Mapper;

/**
 * SSOT 航班动态主表 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltDynamicFlightMapper extends BaseMapper<FltDynamicFlight> {
}
