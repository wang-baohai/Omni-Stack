package com.omni.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.project.entity.Project;
import org.apache.ibatis.annotations.Mapper;

/** {@link Project} 数据访问。 */
@Mapper
public interface ProjectMapper extends BaseMapper<Project> {
}
