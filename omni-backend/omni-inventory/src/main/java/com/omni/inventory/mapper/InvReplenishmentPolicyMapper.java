package com.omni.inventory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.inventory.entity.InvReplenishmentPolicy;
import org.apache.ibatis.annotations.Mapper;

/**
 * 补货策略 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface InvReplenishmentPolicyMapper extends BaseMapper<InvReplenishmentPolicy> {
}
