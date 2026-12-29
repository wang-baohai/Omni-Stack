package com.omni.pricing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.pricing.entity.PrcFlightCost;
import org.apache.ibatis.annotations.Mapper;

/**
 * 客货机航班变动成本 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface PrcFlightCostMapper extends BaseMapper<PrcFlightCost> {
}
