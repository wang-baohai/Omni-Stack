package com.omni.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omni.project.entity.ProjectMember;
import org.apache.ibatis.annotations.Mapper;

/** {@link ProjectMember} 数据访问。 */
@Mapper
public interface ProjectMemberMapper extends BaseMapper<ProjectMember> {
}
