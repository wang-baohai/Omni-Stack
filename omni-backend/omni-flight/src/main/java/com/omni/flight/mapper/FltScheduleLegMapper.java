package com.omni.flight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.flight.entity.FltScheduleLeg;
import org.apache.ibatis.annotations.Mapper;

/**
 * 班期计划航段明细 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface FltScheduleLegMapper extends BaseMapper<FltScheduleLeg> {
}
