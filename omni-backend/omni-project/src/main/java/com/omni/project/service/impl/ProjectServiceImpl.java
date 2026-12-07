package com.omni.project.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.project.dto.ProjectDtos;
import com.omni.project.entity.Project;
import com.omni.project.entity.ProjectBudgetBaseline;
import com.omni.project.entity.ProjectMember;
import com.omni.project.entity.ProjectRateSnapshot;
import com.omni.project.entity.ProjectTask;
import com.omni.project.entity.ProjectTimesheet;
import com.omni.project.mapper.ProjectBudgetBaselineMapper;
import com.omni.project.mapper.ProjectMapper;
import com.omni.project.mapper.ProjectMemberMapper;
import com.omni.project.mapper.ProjectRateSnapshotMapper;
import com.omni.project.mapper.ProjectTaskMapper;
import com.omni.project.mapper.ProjectTimesheetMapper;
import com.omni.project.service.ProjectService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 项目与工时服务实现。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class ProjectServiceImpl implements ProjectService {

    private final ProjectMapper projectMapper;
    private final ProjectMemberMapper memberMapper;
    private final ProjectTaskMapper taskMapper;
    private final ProjectBudgetBaselineMapper budgetMapper;
    private final ProjectTimesheetMapper timesheetMapper;
    private final ProjectRateSnapshotMapper rateSnapshotMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectDtos.ProjectView create(ProjectDtos.ProjectCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Project existing = projectMapper.selectOne(new LambdaQueryWrapper<Project>()
                .eq(Project::getTenantId, tenantId)
                .eq(Project::getRequestId, request.getRequestId())
                .last("LIMIT 1"));
        if (existing != null) {
            return projectView(existing);
        }
        LocalDate start = parseDate(request.getStartDate(), "开始日期");
        LocalDate end = request.getEndDate() == null || request.getEndDate().isBlank()
                ? null : parseDate(request.getEndDate(), "结束日期");
        if (end != null && end.isBefore(start)) {
            throw new BusinessException(400, "结束日期不能早于开始日期");
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        Project project = new Project();
        project.setTenantId(tenantId);
        project.setLegalEntityCode(request.getLegalEntityCode());
        project.setProjectCode(request.getProjectCode());
        project.setProjectName(request.getProjectName());
        project.setOwnerUserId(request.getOwnerUserId() == null
                ? identity.userId() : request.getOwnerUserId());
        project.setOwnerUnitId(request.getOwnerUnitId());
        project.setStartDate(start);
        project.setEndDate(end);
        project.setCurrencyCode(request.getCurrencyCode() == null
                ? "CNY" : request.getCurrencyCode());
        project.setStatus("ACTIVE");
        project.setRequestId(request.getRequestId());
        project.setVersion(0);
        project.setDeleted(0);
        project.setCreateBy(identity.username());
        project.setUpdateBy(identity.username());
        try {
            projectMapper.insert(project);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "项目编码或请求 ID 已存在");
        }
        return projectView(project);
    }

    /** {@inheritDoc} */
    @Override
    public List<ProjectDtos.ProjectView> projects() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        List<Long> memberProjectIds = memberMapper.selectList(
                        new LambdaQueryWrapper<ProjectMember>()
                                .eq(ProjectMember::getTenantId, tenantId)
                                .eq(ProjectMember::getUserId, identity.userId()))
                .stream().map(ProjectMember::getProjectId).toList();
        return projectMapper.selectList(new LambdaQueryWrapper<Project>()
                        .eq(Project::getTenantId, tenantId)
                        .orderByDesc(Project::getId))
                .stream()
                .filter(project -> "admin".equals(identity.username())
                        || identity.userId().equals(project.getOwnerUserId())
                        || memberProjectIds.contains(project.getId()))
                .map(this::projectView)
                .toList();
    }

    /** {@inheritDoc} */
    @Override
    public ProjectDtos.ProjectView project(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return projectView(requireAccessibleProject(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addMember(Long projectId, ProjectDtos.MemberRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireAccessibleProject(tenantId, projectId);
        ProjectMember member = new ProjectMember();
        member.setTenantId(tenantId);
        member.setProjectId(projectId);
        member.setUserId(request.getUserId());
        member.setMemberRole(request.getMemberRole() == null
                ? "MEMBER" : request.getMemberRole());
        member.setVersion(0);
        member.setDeleted(0);
        member.setCreateBy(ServiceIdentityContext.require().username());
        member.setUpdateBy(ServiceIdentityContext.require().username());
        try {
            memberMapper.insert(member);
        } catch (DuplicateKeyException ignored) {
            // 成员已存在视为幂等
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectDtos.TaskView createTask(Long projectId, ProjectDtos.TaskRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireAccessibleProject(tenantId, projectId);
        ProjectTask existing = taskMapper.selectOne(new LambdaQueryWrapper<ProjectTask>()
                .eq(ProjectTask::getTenantId, tenantId)
                .eq(ProjectTask::getProjectId, projectId)
                .eq(ProjectTask::getTaskCode, request.getTaskCode())
                .last("LIMIT 1"));
        if (existing != null) {
            return taskView(existing);
        }
        ProjectTask task = new ProjectTask();
        task.setTenantId(tenantId);
        task.setProjectId(projectId);
        task.setTaskCode(request.getTaskCode());
        task.setTaskName(request.getTaskName());
        task.setAssigneeUserId(request.getAssigneeUserId());
        task.setPlannedHours(nonNegative(request.getPlannedHours(), "计划工时"));
        task.setStatus("OPEN");
        task.setVersion(0);
        task.setDeleted(0);
        task.setCreateBy(ServiceIdentityContext.require().username());
        task.setUpdateBy(ServiceIdentityContext.require().username());
        taskMapper.insert(task);
        return taskView(task);
    }

    /** {@inheritDoc} */
    @Override
    public List<ProjectDtos.TaskView> tasks(Long projectId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireAccessibleProject(tenantId, projectId);
        return taskMapper.selectList(new LambdaQueryWrapper<ProjectTask>()
                        .eq(ProjectTask::getTenantId, tenantId)
                        .eq(ProjectTask::getProjectId, projectId)
                        .orderByAsc(ProjectTask::getId))
                .stream().map(this::taskView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectDtos.BudgetView saveBudget(
            Long projectId, ProjectDtos.BudgetRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireAccessibleProject(tenantId, projectId);
        int nextVersion = budgetMapper.selectList(
                        new LambdaQueryWrapper<ProjectBudgetBaseline>()
                                .eq(ProjectBudgetBaseline::getTenantId, tenantId)
                                .eq(ProjectBudgetBaseline::getProjectId, projectId))
                .stream().map(ProjectBudgetBaseline::getVersionNo)
                .max(Integer::compareTo).orElse(0) + 1;
        budgetMapper.update(null, new LambdaUpdateWrapper<ProjectBudgetBaseline>()
                .eq(ProjectBudgetBaseline::getTenantId, tenantId)
                .eq(ProjectBudgetBaseline::getProjectId, projectId)
                .eq(ProjectBudgetBaseline::getStatus, "ACTIVE")
                .set(ProjectBudgetBaseline::getStatus, "SUPERSEDED")
                .setSql("version = version + 1"));
        ProjectBudgetBaseline baseline = new ProjectBudgetBaseline();
        baseline.setTenantId(tenantId);
        baseline.setProjectId(projectId);
        baseline.setVersionNo(nextVersion);
        baseline.setBudgetAmount(nonNegative(request.getBudgetAmount(), "预算金额"));
        baseline.setCurrencyCode(request.getCurrencyCode() == null
                ? "CNY" : request.getCurrencyCode());
        baseline.setApprovedBy(request.getApprovedBy());
        baseline.setApprovedAt(LocalDateTime.now());
        baseline.setStatus("ACTIVE");
        baseline.setVersion(0);
        baseline.setDeleted(0);
        baseline.setCreateBy(ServiceIdentityContext.require().username());
        baseline.setUpdateBy(ServiceIdentityContext.require().username());
        budgetMapper.insert(baseline);
        return budgetView(baseline);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectDtos.TimesheetView createTimesheet(
            ProjectDtos.TimesheetCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Project project = requireAccessibleProject(tenantId, request.getProjectId());
        ProjectTimesheet existing = timesheetMapper.selectOne(
                new LambdaQueryWrapper<ProjectTimesheet>()
                        .eq(ProjectTimesheet::getTenantId, tenantId)
                        .eq(ProjectTimesheet::getSubmitActionId, request.getActionId())
                        .last("LIMIT 1"));
        if (existing != null) {
            return timesheetView(existing);
        }
        ProjectTask task = taskMapper.selectOne(new LambdaQueryWrapper<ProjectTask>()
                .eq(ProjectTask::getTenantId, tenantId)
                .eq(ProjectTask::getId, request.getTaskId())
                .eq(ProjectTask::getProjectId, project.getId())
                .last("LIMIT 1"));
        if (task == null) {
            throw new BusinessException(404, "项目任务不存在");
        }
        BigDecimal hours = positive(request.getHours(), "工时");
        if (hours.compareTo(new BigDecimal("24")) > 0) {
            throw new BusinessException(400, "单日工时不能超过 24");
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        ProjectTimesheet timesheet = new ProjectTimesheet();
        timesheet.setTenantId(tenantId);
        timesheet.setProjectId(project.getId());
        timesheet.setTaskId(task.getId());
        timesheet.setUserId(identity.userId());
        timesheet.setWorkDate(parseDate(request.getWorkDate(), "工作日期"));
        timesheet.setHours(hours);
        timesheet.setDescription(request.getDescription());
        timesheet.setStatus("SUBMITTED");
        timesheet.setSubmitActionId(request.getActionId());
        timesheet.setVersion(0);
        timesheet.setDeleted(0);
        timesheet.setCreateBy(identity.username());
        timesheet.setUpdateBy(identity.username());
        timesheetMapper.insert(timesheet);
        return timesheetView(timesheet);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectDtos.TimesheetView confirmTimesheet(
            Long id, ProjectDtos.TimesheetConfirmRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProjectTimesheet timesheet = requireTimesheet(tenantId, id);
        requireAccessibleProject(tenantId, timesheet.getProjectId());
        boolean confirmed = "CONFIRMED".equals(timesheet.getStatus());
        if (!confirmed && !"SUBMITTED".equals(timesheet.getStatus())) {
            throw new BusinessException(409, "只有已提交工时可确认");
        }
        BigDecimal rate = nonNegative(request.getRatePerHour(), "费率").setScale(6, RoundingMode.HALF_UP);
        if (confirmed) {
            if (!request.getActionId().equals(timesheet.getConfirmActionId())) {
                throw new BusinessException(409, "工时已确认");
            }
            boolean sameRate = rateSnapshotMapper.exists(new LambdaQueryWrapper<ProjectRateSnapshot>()
                    .eq(ProjectRateSnapshot::getTenantId, tenantId)
                    .eq(ProjectRateSnapshot::getId, timesheet.getRateSnapshotId())
                    .eq(ProjectRateSnapshot::getConfirmedActionId, request.getActionId())
                    .eq(ProjectRateSnapshot::getRatePerHour, rate));
            if (!sameRate) {
                throw new BusinessException(409, "已确认工时须按原费率重放");
            }
            return timesheetView(timesheet);
        }
        ProjectRateSnapshot snapshot = new ProjectRateSnapshot();
        snapshot.setTenantId(tenantId);
        snapshot.setProjectId(timesheet.getProjectId());
        snapshot.setUserId(timesheet.getUserId());
        snapshot.setRatePerHour(rate);
        snapshot.setEffectiveFrom(timesheet.getWorkDate());
        snapshot.setConfirmedActionId(request.getActionId());
        snapshot.setVersion(0);
        snapshot.setDeleted(0);
        snapshot.setCreateBy(ServiceIdentityContext.require().username());
        snapshot.setUpdateBy(ServiceIdentityContext.require().username());
        try {
            rateSnapshotMapper.insert(snapshot);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "确认动作已使用，请核对原工时和费率");
        }
        timesheet.setStatus("CONFIRMED");
        timesheet.setConfirmActionId(request.getActionId());
        timesheet.setRateSnapshotId(snapshot.getId());
        timesheet.setUpdateBy(ServiceIdentityContext.require().username());
        if (timesheetMapper.updateById(timesheet) != 1) {
            throw new BusinessException(409, "工时已变化，请核对后重试");
        }
        return timesheetView(timesheet);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProjectDtos.TimesheetView returnTimesheet(
            Long id, ProjectDtos.TimesheetReturnRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        ProjectTimesheet timesheet = requireTimesheet(tenantId, id);
        requireAccessibleProject(tenantId, timesheet.getProjectId());
        if ("RETURNED".equals(timesheet.getStatus())) {
            return timesheetView(timesheet);
        }
        if (!"SUBMITTED".equals(timesheet.getStatus())) {
            throw new BusinessException(409, "只有已提交工时可退回");
        }
        timesheet.setStatus("RETURNED");
        timesheet.setReturnedReason(request.getReason());
        timesheet.setUpdateBy(ServiceIdentityContext.require().username());
        timesheetMapper.updateById(timesheet);
        return timesheetView(timesheet);
    }

    /** {@inheritDoc} */
    @Override
    public List<ProjectDtos.TimesheetView> timesheets(Long projectId, String status) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireAccessibleProject(tenantId, projectId);
        LambdaQueryWrapper<ProjectTimesheet> wrapper = new LambdaQueryWrapper<ProjectTimesheet>()
                .eq(ProjectTimesheet::getTenantId, tenantId)
                .eq(ProjectTimesheet::getProjectId, projectId)
                .orderByDesc(ProjectTimesheet::getId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(ProjectTimesheet::getStatus, status);
        }
        return timesheetMapper.selectList(wrapper).stream()
                .map(this::timesheetView).toList();
    }

    /** {@inheritDoc} */
    @Override
    public ProjectDtos.ConfirmedTimesheetList confirmedTimesheets(
            Long tenantId, String period, Long afterId) {
        if (period == null || !period.matches("\\d{4}-\\d{2}")) {
            throw new BusinessException(400, "期间格式必须为 yyyy-MM");
        }
        LocalDate start = LocalDate.parse(period + "-01");
        LocalDate end = start.plusMonths(1).minusDays(1);
        List<ProjectTimesheet> rows = timesheetMapper.selectList(
                new LambdaQueryWrapper<ProjectTimesheet>()
                        .eq(ProjectTimesheet::getTenantId, tenantId)
                        .eq(ProjectTimesheet::getStatus, "CONFIRMED")
                        .between(ProjectTimesheet::getWorkDate, start, end)
                        .gt(afterId != null, ProjectTimesheet::getId, afterId)
                        .orderByAsc(ProjectTimesheet::getId)
                        .last("LIMIT 200"));
        List<ProjectDtos.ConfirmedTimesheetView> items = new ArrayList<>();
        for (ProjectTimesheet row : rows) {
            ProjectDtos.ConfirmedTimesheetView view =
                    new ProjectDtos.ConfirmedTimesheetView();
            view.setId(row.getId());
            view.setProjectId(row.getProjectId());
            view.setTaskId(row.getTaskId());
            view.setUserId(row.getUserId());
            view.setWorkDate(row.getWorkDate().toString());
            view.setHours(row.getHours().toPlainString());
            view.setConfirmActionId(row.getConfirmActionId());
            BigDecimal rate = BigDecimal.ZERO;
            if (row.getRateSnapshotId() != null) {
                ProjectRateSnapshot snapshot = rateSnapshotMapper.selectById(
                        row.getRateSnapshotId());
                if (snapshot != null) {
                    rate = snapshot.getRatePerHour();
                }
            }
            view.setRatePerHour(rate.toPlainString());
            view.setAmount(row.getHours().multiply(rate)
                    .setScale(2, RoundingMode.HALF_UP).toPlainString());
            items.add(view);
        }
        ProjectDtos.ConfirmedTimesheetList list = new ProjectDtos.ConfirmedTimesheetList();
        list.setPeriod(period);
        list.setItems(items);
        return list;
    }

    /** {@inheritDoc} */
    @Override
    public ProjectDtos.ProjectScope projectScope(Long projectId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Project project = requireAccessibleProject(tenantId, projectId);
        return new ProjectDtos.ProjectScope(tenantId, project.getId(), project.getLegalEntityCode(),
                project.getCurrencyCode(), project.getStatus());
    }

    private Project requireAccessibleProject(Long tenantId, Long projectId) {
        Project project = projectMapper.selectOne(new LambdaQueryWrapper<Project>()
                .eq(Project::getTenantId, tenantId)
                .eq(Project::getId, projectId)
                .last("LIMIT 1"));
        if (project == null) {
            throw new BusinessException(404, "项目不存在");
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        if ("admin".equals(identity.username())
                || identity.userId().equals(project.getOwnerUserId())) {
            return project;
        }
        boolean member = memberMapper.selectCount(new LambdaQueryWrapper<ProjectMember>()
                .eq(ProjectMember::getTenantId, tenantId)
                .eq(ProjectMember::getProjectId, projectId)
                .eq(ProjectMember::getUserId, identity.userId())) > 0;
        if (!member) {
            throw new BusinessException(403, "无权访问该项目");
        }
        return project;
    }

    private ProjectTimesheet requireTimesheet(Long tenantId, Long id) {
        ProjectTimesheet timesheet = timesheetMapper.selectOne(
                new LambdaQueryWrapper<ProjectTimesheet>()
                        .eq(ProjectTimesheet::getTenantId, tenantId)
                        .eq(ProjectTimesheet::getId, id)
                        .last("LIMIT 1"));
        if (timesheet == null) {
            throw new BusinessException(404, "工时记录不存在");
        }
        return timesheet;
    }

    private ProjectDtos.ProjectView projectView(Project project) {
        ProjectDtos.ProjectView view = new ProjectDtos.ProjectView();
        view.setId(project.getId());
        view.setProjectCode(project.getProjectCode());
        view.setProjectName(project.getProjectName());
        view.setLegalEntityCode(project.getLegalEntityCode());
        view.setOwnerUserId(project.getOwnerUserId());
        view.setOwnerUnitId(project.getOwnerUnitId());
        view.setStartDate(project.getStartDate() == null ? null
                : project.getStartDate().toString());
        view.setEndDate(project.getEndDate() == null ? null
                : project.getEndDate().toString());
        view.setStatus(project.getStatus());
        view.setCurrencyCode(project.getCurrencyCode());
        return view;
    }

    private ProjectDtos.TaskView taskView(ProjectTask task) {
        ProjectDtos.TaskView view = new ProjectDtos.TaskView();
        view.setId(task.getId());
        view.setProjectId(task.getProjectId());
        view.setTaskCode(task.getTaskCode());
        view.setTaskName(task.getTaskName());
        view.setAssigneeUserId(task.getAssigneeUserId());
        view.setPlannedHours(task.getPlannedHours().toPlainString());
        view.setStatus(task.getStatus());
        return view;
    }

    private ProjectDtos.BudgetView budgetView(ProjectBudgetBaseline baseline) {
        ProjectDtos.BudgetView view = new ProjectDtos.BudgetView();
        view.setId(baseline.getId());
        view.setProjectId(baseline.getProjectId());
        view.setVersionNo(baseline.getVersionNo());
        view.setBudgetAmount(baseline.getBudgetAmount().toPlainString());
        view.setCurrencyCode(baseline.getCurrencyCode());
        view.setApprovedBy(baseline.getApprovedBy());
        view.setStatus(baseline.getStatus());
        return view;
    }

    private ProjectDtos.TimesheetView timesheetView(ProjectTimesheet timesheet) {
        ProjectDtos.TimesheetView view = new ProjectDtos.TimesheetView();
        view.setId(timesheet.getId());
        view.setProjectId(timesheet.getProjectId());
        view.setTaskId(timesheet.getTaskId());
        view.setUserId(timesheet.getUserId());
        view.setWorkDate(timesheet.getWorkDate() == null ? null
                : timesheet.getWorkDate().toString());
        view.setHours(timesheet.getHours().toPlainString());
        view.setStatus(timesheet.getStatus());
        view.setConfirmActionId(timesheet.getConfirmActionId());
        view.setReturnedReason(timesheet.getReturnedReason());
        if (timesheet.getRateSnapshotId() != null) {
            ProjectRateSnapshot snapshot = rateSnapshotMapper.selectById(
                    timesheet.getRateSnapshotId());
            if (snapshot != null) {
                view.setRatePerHour(snapshot.getRatePerHour().toPlainString());
                view.setAmount(timesheet.getHours().multiply(snapshot.getRatePerHour())
                        .setScale(2, RoundingMode.HALF_UP).toPlainString());
            }
        }
        return view;
    }

    private LocalDate parseDate(String value, String label) {
        try {
            return LocalDate.parse(value);
        } catch (Exception exception) {
            throw new BusinessException(400, label + "格式必须为 yyyy-MM-dd");
        }
    }

    private BigDecimal positive(String value, String label) {
        BigDecimal parsed = decimal(value, label);
        if (parsed.signum() <= 0) {
            throw new BusinessException(400, label + "必须为正数");
        }
        return parsed;
    }

    private BigDecimal nonNegative(String value, String label) {
        BigDecimal parsed = decimal(value, label);
        if (parsed.signum() < 0) {
            throw new BusinessException(400, label + "不能为负数");
        }
        return parsed;
    }

    private BigDecimal decimal(String value, String label) {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, label + "格式无效");
        }
    }
}
