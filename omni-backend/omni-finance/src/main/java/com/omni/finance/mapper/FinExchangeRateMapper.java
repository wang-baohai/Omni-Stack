package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinExchangeRate;
import org.apache.ibatis.annotations.Mapper;

/**
 * 汇率快照 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FinExchangeRateMapper extends BaseMapper<FinExchangeRate> {
}
