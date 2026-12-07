package com.omni.master.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.master.entity.MdSyncInbox;
import org.apache.ibatis.annotations.Mapper;

/**
 * 主数据事件同步幂等收件箱 Mapper。
 *
 * @author Omni-Stack Team
 */
@Mapper
public interface MdSyncInboxMapper extends BaseMapper<MdSyncInbox> {
}
