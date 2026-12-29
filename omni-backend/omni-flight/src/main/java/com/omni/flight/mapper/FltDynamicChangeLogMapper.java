package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltDynamicChangeLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 航班动态字段级变更审计日志 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltDynamicChangeLogMapper extends BaseMapper<FltDynamicChangeLog> {
}
