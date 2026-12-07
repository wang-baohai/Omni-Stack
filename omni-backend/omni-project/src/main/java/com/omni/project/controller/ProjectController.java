package com.omni.project.controller;

import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.project.dto.ProjectDtos;
import com.omni.project.service.ProjectService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 项目与工时控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/project")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    /** 查询可访问项目。 */
    @GetMapping("/projects")
    @PreAuthorize("hasAuthority('project:read')")
    @ServiceDataScope(permissionCode = "project:read")
    public R<List<ProjectDtos.ProjectView>> projects() {
        return R.ok(projectService.projects());
    }

    /** 创建项目。 */
    @PostMapping("/projects")
    @PreAuthorize("hasAuthority('project:create')")
    @ServiceDataScope(permissionCode = "project:create")
    public R<ProjectDtos.ProjectView> create(
            @Valid @RequestBody ProjectDtos.ProjectCreateRequest request) {
        return R.ok(projectService.create(request));
    }

    /** 查询项目详情。 */
    @GetMapping("/projects/{id}")
    @PreAuthorize("hasAuthority('project:read')")
    @ServiceDataScope(permissionCode = "project:read")
    public R<ProjectDtos.ProjectView> project(@PathVariable @Positive Long id) {
        return R.ok(projectService.project(id));
    }

    /** 新增项目成员。 */
    @PostMapping("/projects/{id}/members")
    @PreAuthorize("hasAuthority('project:member:manage')")
    @ServiceDataScope(permissionCode = "project:member:manage")
    public R<Void> addMember(@PathVariable @Positive Long id,
                             @Valid @RequestBody ProjectDtos.MemberRequest request) {
        projectService.addMember(id, request);
        return R.ok();
    }

    /** 查询项目任务。 */
    @GetMapping("/projects/{id}/tasks")
    @PreAuthorize("hasAuthority('project:read')")
    @ServiceDataScope(permissionCode = "project:read")
    public R<List<ProjectDtos.TaskView>> tasks(@PathVariable @Positive Long id) {
        return R.ok(projectService.tasks(id));
    }

    /** 新增项目任务。 */
    @PostMapping("/projects/{id}/tasks")
    @PreAuthorize("hasAuthority('project:task:create')")
    @ServiceDataScope(permissionCode = "project:task:create")
    public R<ProjectDtos.TaskView> createTask(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ProjectDtos.TaskRequest request) {
        return R.ok(projectService.createTask(id, request));
    }

    /** 保存预算基线。 */
    @PostMapping("/projects/{id}/budgets")
    @PreAuthorize("hasAuthority('project:budget:create')")
    @ServiceDataScope(permissionCode = "project:budget:create")
    public R<ProjectDtos.BudgetView> saveBudget(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ProjectDtos.BudgetRequest request) {
        return R.ok(projectService.saveBudget(id, request));
    }

    /** 创建并提交工时。 */
    @PostMapping("/timesheets")
    @PreAuthorize("hasAuthority('project:timesheet:create')")
    @ServiceDataScope(permissionCode = "project:timesheet:create")
    public R<ProjectDtos.TimesheetView> createTimesheet(
            @Valid @RequestBody ProjectDtos.TimesheetCreateRequest request) {
        return R.ok(projectService.createTimesheet(request));
    }

    /** 查询项目工时。 */
    @GetMapping("/timesheets")
    @PreAuthorize("hasAuthority('project:read')")
    @ServiceDataScope(permissionCode = "project:read")
    public R<List<ProjectDtos.TimesheetView>> timesheets(
            @RequestParam @Positive Long projectId,
            @RequestParam(required = false) String status) {
        return R.ok(projectService.timesheets(projectId, status));
    }

    /** 确认工时。 */
    @PostMapping("/timesheets/{id}/confirm")
    @PreAuthorize("hasAuthority('project:timesheet:confirm')")
    @ServiceDataScope(permissionCode = "project:timesheet:confirm")
    public R<ProjectDtos.TimesheetView> confirmTimesheet(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ProjectDtos.TimesheetConfirmRequest request) {
        return R.ok(projectService.confirmTimesheet(id, request));
    }

    /** 退回工时。 */
    @PostMapping("/timesheets/{id}/return")
    @PreAuthorize("hasAuthority('project:timesheet:confirm')")
    @ServiceDataScope(permissionCode = "project:timesheet:confirm")
    public R<ProjectDtos.TimesheetView> returnTimesheet(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ProjectDtos.TimesheetReturnRequest request) {
        return R.ok(projectService.returnTimesheet(id, request));
    }
}
