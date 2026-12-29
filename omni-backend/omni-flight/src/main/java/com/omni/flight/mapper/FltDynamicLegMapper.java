package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltDynamicLeg;
import org.apache.ibatis.annotations.Mapper;

/**
 * 航班动态航段 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltDynamicLegMapper extends BaseMapper<FltDynamicLeg> {
}
