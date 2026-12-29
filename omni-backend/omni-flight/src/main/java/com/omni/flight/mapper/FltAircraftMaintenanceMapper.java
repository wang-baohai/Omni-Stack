package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltAircraftMaintenance;
import org.apache.ibatis.annotations.Mapper;

/** 飞机维修计划 Mapper。 */
@Mapper
public interface FltAircraftMaintenanceMapper extends BaseMapper<FltAircraftMaintenance> {
}
