package com.omni.hr.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.hr.entity.HrEmployee;
import org.apache.ibatis.annotations.Mapper;

/** {@link HrEmployee} 数据访问。 */
@Mapper
public interface HrEmployeeMapper extends BaseMapper<HrEmployee> {
}
