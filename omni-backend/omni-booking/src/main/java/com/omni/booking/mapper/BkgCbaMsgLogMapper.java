package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgCbaMsgLog;
import org.apache.ibatis.annotations.Mapper;

/** CBA 与 FBL 报文发送日志 Mapper。 */
@Mapper
public interface BkgCbaMsgLogMapper extends BaseMapper<BkgCbaMsgLog> {
}
