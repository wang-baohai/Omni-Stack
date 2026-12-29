package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltSchedule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 班期计划主表 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltScheduleMapper extends BaseMapper<FltSchedule> {
}
