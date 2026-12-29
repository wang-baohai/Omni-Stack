package com.omni.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.booking.entity.BkgUserSetting;
import org.apache.ibatis.annotations.Mapper;

/** 用户营销归属与权限绑定 Mapper。 */
@Mapper
public interface BkgUserSettingMapper extends BaseMapper<BkgUserSetting> {
}
