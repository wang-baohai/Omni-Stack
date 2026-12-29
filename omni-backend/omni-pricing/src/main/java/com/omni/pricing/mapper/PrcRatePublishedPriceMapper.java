package com.omni.pricing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import org.apache.ibatis.annotations.Mapper;

/** 发布态 3 表读模型-有序价格明细 Mapper。 */
@Mapper
public interface PrcRatePublishedPriceMapper extends BaseMapper<PrcRatePublishedPrice> {
}
