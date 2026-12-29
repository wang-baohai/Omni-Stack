package com.omni.pricing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.pricing.entity.PrcEventInbox;
import org.apache.ibatis.annotations.Mapper;

/**
 * 运价服务事件消费幂等收件箱 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface PrcEventInboxMapper extends BaseMapper<PrcEventInbox> {
}
