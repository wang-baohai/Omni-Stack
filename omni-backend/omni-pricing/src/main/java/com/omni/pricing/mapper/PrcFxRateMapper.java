package com.omni.pricing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.pricing.entity.PrcFxRate;
import org.apache.ibatis.annotations.Mapper;

/**
 * 运价币种汇率表 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface PrcFxRateMapper extends BaseMapper<PrcFxRate> {
}
