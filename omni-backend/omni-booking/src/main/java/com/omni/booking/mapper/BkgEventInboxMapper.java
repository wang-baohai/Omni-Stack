package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgEventInbox;
import org.apache.ibatis.annotations.Mapper;

/** 订舱事件幂等收件箱 Mapper。 */
@Mapper
public interface BkgEventInboxMapper extends BaseMapper<BkgEventInbox> {
}
