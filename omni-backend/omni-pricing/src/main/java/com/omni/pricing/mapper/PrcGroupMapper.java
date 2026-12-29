package com.omni.pricing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.pricing.entity.PrcGroup;
import org.apache.ibatis.annotations.Mapper;

/**
 * 运价多态分组主表 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface PrcGroupMapper extends BaseMapper<PrcGroup> {
}
