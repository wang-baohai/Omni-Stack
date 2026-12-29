package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltScheduleLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 班期计划操作审计日志 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltScheduleLogMapper extends BaseMapper<FltScheduleLog> {
}
