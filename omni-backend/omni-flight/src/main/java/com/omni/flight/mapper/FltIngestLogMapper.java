package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltIngestLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 多源航班报文接入清洗日志 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltIngestLogMapper extends BaseMapper<FltIngestLog> {
}
