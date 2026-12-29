package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltSingleRoute;
import org.apache.ibatis.annotations.Mapper;

/**
 * O&amp;D 单航线直达运力覆盖索引 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltSingleRouteMapper extends BaseMapper<FltSingleRoute> {
}
