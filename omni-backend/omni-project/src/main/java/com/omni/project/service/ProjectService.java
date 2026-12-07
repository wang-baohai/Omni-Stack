package com.omni.project.service;

import com.omni.project.dto.ProjectDtos;

import java.util.List;

/**
 * 项目与工时服务。
 *
 * @author Omni-Stack Team
 */
public interface ProjectService {

    /** 创建项目（按 requestId 幂等）。 */
    ProjectDtos.ProjectView create(ProjectDtos.ProjectCreateRequest request);

    /** 查询可访问项目。 */
    List<ProjectDtos.ProjectView> projects();

    /** 查询项目详情（越权拒绝）。 */
    ProjectDtos.ProjectView project(Long id);

    /** 核对当前委托用户的成员范围，返回项目的财务归属。 */
    ProjectDtos.ProjectScope projectScope(Long projectId);

    /** 新增项目成员。 */
    void addMember(Long projectId, ProjectDtos.MemberRequest request);

    /** 新增任务。 */
    ProjectDtos.TaskView createTask(Long projectId, ProjectDtos.TaskRequest request);

    /** 查询任务。 */
    List<ProjectDtos.TaskView> tasks(Long projectId);

    /** 保存预算基线。 */
    ProjectDtos.BudgetView saveBudget(Long projectId, ProjectDtos.BudgetRequest request);

    /** 创建并提交工时。 */
    ProjectDtos.TimesheetView createTimesheet(ProjectDtos.TimesheetCreateRequest request);

    /** 确认工时并写费率快照。 */
    ProjectDtos.TimesheetView confirmTimesheet(
            Long id, ProjectDtos.TimesheetConfirmRequest request);

    /** 退回工时。 */
    ProjectDtos.TimesheetView returnTimesheet(
            Long id, ProjectDtos.TimesheetReturnRequest request);

    /** 查询项目工时。 */
    List<ProjectDtos.TimesheetView> timesheets(Long projectId, String status);

    /** 查询已确认工时费用（C-17）。 */
    ProjectDtos.ConfirmedTimesheetList confirmedTimesheets(
            Long tenantId, String period, Long afterId);
}
