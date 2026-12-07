package com.omni.finance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.finance.entity.FinTaxPostingRule;
import org.apache.ibatis.annotations.Mapper;

/** 读取账簿的票据过账映射。 */
@Mapper
public interface FinTaxPostingRuleMapper extends BaseMapper<FinTaxPostingRule> {
}
