package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgReservation;
import org.apache.ibatis.annotations.Mapper;

/** 订舱主表 Mapper。 */
@Mapper
public interface BkgReservationMapper extends BaseMapper<BkgReservation> {
}
