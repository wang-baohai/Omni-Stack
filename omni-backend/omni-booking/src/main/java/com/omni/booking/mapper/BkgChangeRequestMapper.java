package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgChangeRequest;
import org.apache.ibatis.annotations.Mapper;

/** 订舱变更审批申请单 Mapper。 */
@Mapper
public interface BkgChangeRequestMapper extends BaseMapper<BkgChangeRequest> {
}
