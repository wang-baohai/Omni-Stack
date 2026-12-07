package com.omni.hr.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.internal.InternalUserDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.ApprovedPayrollNet;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.HrLeaveApprovalIntent;
import com.omni.common.service.datascope.ServiceDataScopeContext;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.hr.client.AuthInternalClient;
import com.omni.hr.client.HrWorkflowClient;
import com.omni.hr.dto.HrDtos;
import com.omni.hr.entity.HrAccountMapping;
import com.omni.hr.entity.HrAttendance;
import com.omni.hr.entity.HrEmployee;
import com.omni.hr.entity.HrEmployment;
import com.omni.hr.entity.HrLeaveBalance;
import com.omni.hr.entity.HrLeaveRequest;
import com.omni.hr.entity.HrPayrollBatch;
import com.omni.hr.mapper.HrAccountMappingMapper;
import com.omni.hr.mapper.HrAttendanceMapper;
import com.omni.hr.mapper.HrEmployeeMapper;
import com.omni.hr.mapper.HrEmploymentMapper;
import com.omni.hr.mapper.HrLeaveBalanceMapper;
import com.omni.hr.mapper.HrLeaveRequestMapper;
import com.omni.hr.mapper.HrPayrollBatchMapper;
import com.omni.hr.service.HrPayrollHandoffService;
import com.omni.hr.service.HrService;
import com.omni.hr.service.PayrollInputService;
import feign.FeignException;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 员工、考勤休假与工资交接实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HrServiceImpl implements HrService {

    private static final String LEAVE_TYPE = HrLeaveApprovalIntent.BUSINESS_TYPE;

    private final HrEmployeeMapper employeeMapper;
    private final HrEmploymentMapper employmentMapper;
    private final HrAccountMappingMapper mappingMapper;
    private final HrAttendanceMapper attendanceMapper;
    private final HrLeaveRequestMapper leaveMapper;
    private final HrLeaveBalanceMapper balanceMapper;
    private final HrPayrollBatchMapper payrollMapper;
    private final AuthInternalClient authInternalClient;
    private final HrWorkflowClient workflowClient;
    private final HrPayrollHandoffService payrollHandoffService;
    private final PayrollInputService payrollInputService;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public HrDtos.EmployeeView createEmployee(HrDtos.EmployeeCreateRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        HrEmployee existing = employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, tenantId)
                .eq(HrEmployee::getEmployeeNo, request.getEmployeeNo())
                .last("LIMIT 1"));
        if (existing != null) {
            return employeeView(tenantId, existing);
        }
        if (request.getUserId() != null) {
            requireUser(tenantId, request.getUserId());
        }
        if (request.getDepartmentId() != null) {
            requireOrg(tenantId, request.getDepartmentId());
        }
        ServiceRequestIdentity identity = ServiceIdentityContext.require();
        HrEmployee employee = new HrEmployee();
        employee.setTenantId(tenantId);
        employee.setEmployeeNo(request.getEmployeeNo());
        employee.setEmployeeName(request.getEmployeeName());
        employee.setGender(request.getGender());
        employee.setBirthDate(parseOptionalDate(request.getBirthDate(), "出生日期"));
        employee.setIdType(request.getIdType());
        employee.setIdNumber(request.getIdNumber());
        employee.setPhone(request.getPhone());
        employee.setEmail(request.getEmail());
        employee.setBankAccount(request.getBankAccount());
        employee.setStatus("ACTIVE");
        employee.setVersion(0);
        employee.setDeleted(0);
        employee.setCreateBy(identity.username());
        employee.setUpdateBy(identity.username());
        try {
            employeeMapper.insert(employee);
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(409, "员工编号已存在");
        }
        HrEmployment employment = new HrEmployment();
        employment.setTenantId(tenantId);
        employment.setEmployeeId(employee.getId());
        employment.setLegalEntityCode(request.getLegalEntityCode());
        employment.setDepartmentId(request.getDepartmentId());
        employment.setPositionName(request.getPositionName());
        employment.setManagerUserId(request.getManagerUserId());
        employment.setHireDate(parseDate(request.getHireDate(), "入职日期"));
        employment.setLeaveDate(parseOptionalDate(request.getLeaveDate(), "离职日期"));
        employment.setEmploymentStatus("ACTIVE");
        employment.setBaseSalary(request.getBaseSalary() == null ? null
                : nonNegative(request.getBaseSalary(), "基本工资"));
        employment.setVersion(0);
        employment.setDeleted(0);
        employment.setCreateBy(identity.username());
        employment.setUpdateBy(identity.username());
        employmentMapper.insert(employment);
        if (request.getUserId() != null) {
            HrAccountMapping mapping = new HrAccountMapping();
            mapping.setTenantId(tenantId);
            mapping.setEmployeeId(employee.getId());
            mapping.setUserId(request.getUserId());
            mapping.setStatus("ACTIVE");
            mapping.setVersion(0);
            mapping.setDeleted(0);
            mapping.setCreateBy(identity.username());
            mapping.setUpdateBy(identity.username());
            mappingMapper.insert(mapping);
        }
        return employeeView(tenantId, employee);
    }

    /** {@inheritDoc} */
    @Override
    public List<HrDtos.EmployeeView> employees() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Long userId = ServiceIdentityContext.require().userId();
        List<HrEmployee> rows;
        if (isHr()) {
            rows = employeeMapper.selectList(new LambdaQueryWrapper<HrEmployee>()
                    .eq(HrEmployee::getTenantId, tenantId)
                    .orderByDesc(HrEmployee::getId));
        } else {
            List<Long> ids = new ArrayList<>();
            Long selfId = selfEmployeeId(tenantId, userId);
            if (selfId != null) {
                ids.add(selfId);
            }
            for (HrEmployment report : employmentMapper.selectList(
                    new LambdaQueryWrapper<HrEmployment>()
                            .eq(HrEmployment::getTenantId, tenantId)
                            .eq(HrEmployment::getManagerUserId, userId))) {
                ids.add(report.getEmployeeId());
            }
            if (ids.isEmpty()) {
                return List.of();
            }
            rows = employeeMapper.selectList(new LambdaQueryWrapper<HrEmployee>()
                    .eq(HrEmployee::getTenantId, tenantId)
                    .in(HrEmployee::getId, ids)
                    .orderByDesc(HrEmployee::getId));
        }
        return rows.stream().map(employee -> employeeView(tenantId, employee)).toList();
    }

    /** {@inheritDoc} */
    @Override
    public HrDtos.EmployeeView employee(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        return employeeView(tenantId, requireScopedEmployee(tenantId, id));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public HrDtos.AttendanceView recordAttendance(HrDtos.AttendanceRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Long userId = ServiceIdentityContext.require().userId();
        Long employeeId = request.getEmployeeId();
        if (employeeId == null) {
            employeeId = selfEmployeeId(tenantId, userId);
        }
        if (employeeId == null) {
            throw new BusinessException(403, "当前账号未映射员工");
        }
        requireScopedEmployee(tenantId, employeeId);
        LocalDate workDate = parseDate(request.getWorkDate(), "考勤日期");
        requireActiveEmployment(tenantId, employeeId, workDate);
        HrAttendance existing = attendanceMapper.selectOne(
                new LambdaQueryWrapper<HrAttendance>()
                        .eq(HrAttendance::getTenantId, tenantId)
                        .eq(HrAttendance::getEmployeeId, employeeId)
                        .eq(HrAttendance::getWorkDate, workDate)
                        .last("LIMIT 1"));
        if (existing != null) {
            return attendanceView(existing);
        }
        BigDecimal hours = nonNegative(request.getHours(), "工时");
        if (hours.compareTo(new BigDecimal("24")) > 0) {
            throw new BusinessException(400, "单日工时不能超过 24");
        }
        HrAttendance attendance = new HrAttendance();
        attendance.setTenantId(tenantId);
        attendance.setEmployeeId(employeeId);
        attendance.setWorkDate(workDate);
        attendance.setClockIn(request.getClockIn());
        attendance.setClockOut(request.getClockOut());
        attendance.setHours(hours);
        attendance.setStatus(request.getStatus() == null ? "NORMAL" : request.getStatus());
        attendance.setSource("MANUAL");
        attendance.setVersion(0);
        attendance.setDeleted(0);
        attendance.setCreateBy(ServiceIdentityContext.require().username());
        attendance.setUpdateBy(ServiceIdentityContext.require().username());
        attendanceMapper.insert(attendance);
        return attendanceView(attendance);
    }

    /** {@inheritDoc} */
    @Override
    public List<HrDtos.AttendanceView> attendance(Long employeeId, String from, String to) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireScopedEmployee(tenantId, employeeId);
        LambdaQueryWrapper<HrAttendance> wrapper = new LambdaQueryWrapper<HrAttendance>()
                .eq(HrAttendance::getTenantId, tenantId)
                .eq(HrAttendance::getEmployeeId, employeeId)
                .orderByAsc(HrAttendance::getWorkDate);
        if (from != null && !from.isBlank()) {
            wrapper.ge(HrAttendance::getWorkDate, parseDate(from, "开始日期"));
        }
        if (to != null && !to.isBlank()) {
            wrapper.le(HrAttendance::getWorkDate, parseDate(to, "结束日期"));
        }
        return attendanceMapper.selectList(wrapper).stream()
                .map(this::attendanceView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public HrDtos.BalanceView initializeBalance(HrDtos.BalanceInitRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (!isHr()) {
            throw new BusinessException(403, "只有 HR 可初始化休假余额");
        }
        requireActiveEmployee(tenantId, request.getEmployeeId());
        BigDecimal total = nonNegative(request.getTotalDays(), "额度");
        HrLeaveBalance balance = balanceMapper.selectOne(
                new LambdaQueryWrapper<HrLeaveBalance>()
                        .eq(HrLeaveBalance::getTenantId, tenantId)
                        .eq(HrLeaveBalance::getEmployeeId, request.getEmployeeId())
                        .eq(HrLeaveBalance::getLeaveType, request.getLeaveType())
                        .eq(HrLeaveBalance::getBalanceYear, request.getBalanceYear())
                        .last("LIMIT 1"));
        if (balance == null) {
            balance = new HrLeaveBalance();
            balance.setTenantId(tenantId);
            balance.setEmployeeId(request.getEmployeeId());
            balance.setLeaveType(request.getLeaveType());
            balance.setBalanceYear(request.getBalanceYear());
            balance.setUsedDays(BigDecimal.ZERO);
            balance.setVersion(0);
            balance.setDeleted(0);
            balance.setCreateBy(ServiceIdentityContext.require().username());
        }
        if (total.compareTo(balance.getUsedDays()) < 0) {
            throw new BusinessException(409, "额度不能低于已使用天数");
        }
        balance.setTotalDays(total);
        balance.setUpdateBy(ServiceIdentityContext.require().username());
        if (balance.getId() == null) {
            balanceMapper.insert(balance);
        } else {
            balanceMapper.updateById(balance);
        }
        return balanceView(balance);
    }

    /** {@inheritDoc} */
    @Override
    public List<HrDtos.BalanceView> balances(Long employeeId, Integer year) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        Long userId = ServiceIdentityContext.require().userId();
        Long target = employeeId == null ? selfEmployeeId(tenantId, userId) : employeeId;
        if (target == null) {
            return List.of();
        }
        requireScopedEmployee(tenantId, target);
        int targetYear = year == null ? LocalDate.now().getYear() : year;
        return balanceMapper.selectList(new LambdaQueryWrapper<HrLeaveBalance>()
                        .eq(HrLeaveBalance::getTenantId, tenantId)
                        .eq(HrLeaveBalance::getEmployeeId, target)
                        .eq(HrLeaveBalance::getBalanceYear, targetYear)
                        .orderByAsc(HrLeaveBalance::getLeaveType))
                .stream().map(this::balanceView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public HrDtos.LeaveView submitLeave(HrDtos.LeaveSubmitRequest request) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        Long self = selfEmployeeId(actor.tenantId(), actor.userId());
        Long employeeId = request.getEmployeeId() == null ? self : request.getEmployeeId();
        if (employeeId == null) {
            throw new BusinessException(403, "当前账号未映射员工");
        }
        if (!employeeId.equals(self) && !hasAuthority("hr:leave:balance:manage")) {
            throw new BusinessException(403, "代提交休假须有管理权限");
        }
        requireScopedEmployee(actor.tenantId(), employeeId);
        LocalDate start = parseDate(request.getStartDate(), "开始日期");
        LocalDate end = parseDate(request.getEndDate(), "结束日期");
        if (end.isBefore(start)) {
            throw new BusinessException(400, "结束日期不能早于开始日期");
        }
        HrLeaveRequest leave = findLeaveByAction(actor.tenantId(), request.getActionId());
        if (leave == null) {
            Long modelVersionId = publishedLeaveModel(actor.tenantId());
            try {
                leave = Objects.requireNonNull(approvalTransaction().execute(transaction ->
                        reserveLeave(actor, employeeId, request, start, end, modelVersionId)));
            } catch (DuplicateKeyException exception) {
                leave = findLeaveByAction(actor.tenantId(), request.getActionId());
                if (leave == null) {
                    throw new BusinessException(409, "休假申请已被占用，请核对原动作后重试");
                }
            }
        }
        if (!employeeId.equals(leave.getEmployeeId()) || !start.equals(leave.getStartDate())
                || !end.equals(leave.getEndDate()) || !request.getLeaveType().equals(leave.getLeaveType())
                || !Objects.equals(request.getReason(), leave.getReason())
                || (leave.getApprovalApplicantUserId() != null && !actor.userId().equals(leave.getApprovalApplicantUserId()))) {
            throw new BusinessException(409, "休假提交动作已关联不同的申请");
        }
        return leaveView(isAwaitingStart(leave) ? startLeaveApproval(actor, leave) : leave);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public HrDtos.LeaveView retryLeaveApproval(Long id) {
        ServiceRequestIdentity actor = ServiceIdentityContext.require();
        HrLeaveRequest leave = requireLeave(actor.tenantId(), id, false);
        requireScopedEmployee(actor.tenantId(), leave.getEmployeeId());
        if (!actor.userId().equals(leave.getApprovalApplicantUserId())) {
            throw new BusinessException(403, "仅原提交人可恢复休假审批");
        }
        return leaveView(isAwaitingStart(leave) ? startLeaveApproval(actor, leave) : leave);
    }

    private HrLeaveRequest reserveLeave(ServiceRequestIdentity actor, Long employeeId, HrDtos.LeaveSubmitRequest request,
                                         LocalDate start, LocalDate end, Long modelVersionId) {
        Long tenantId = actor.tenantId();
        HrEmployee employee = employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, tenantId).eq(HrEmployee::getId, employeeId).last("FOR UPDATE"));
        if (employee == null || !"ACTIVE".equals(employee.getStatus())) {
            throw new BusinessException(409, "员工不在职");
        }
        HrLeaveRequest existing = findLeaveByAction(tenantId, request.getActionId());
        if (existing != null) {
            return existing;
        }
        HrEmployment employment = requireActiveEmployment(tenantId, employeeId, end);
        if (employment.getHireDate() != null && start.isBefore(employment.getHireDate())) {
            throw new BusinessException(409, "休假日期早于员工入职");
        }
        BigDecimal days = new BigDecimal(ChronoUnit.DAYS.between(start, end) + 1)
                .setScale(2, RoundingMode.HALF_UP);
        HrLeaveBalance balance = balanceMapper.selectOne(
                new LambdaQueryWrapper<HrLeaveBalance>()
                        .eq(HrLeaveBalance::getTenantId, tenantId)
                        .eq(HrLeaveBalance::getEmployeeId, employeeId)
                        .eq(HrLeaveBalance::getLeaveType, request.getLeaveType())
                        .eq(HrLeaveBalance::getBalanceYear, start.getYear())
                        .last("LIMIT 1"));
        if (balance == null) {
            throw new BusinessException(409, "休假余额未初始化");
        }
        BigDecimal remaining = balance.getTotalDays().subtract(balance.getUsedDays());
        if (remaining.compareTo(days) < 0) {
            throw new BusinessException(409, "休假余额不足");
        }
        long overlap = leaveMapper.selectCount(new LambdaQueryWrapper<HrLeaveRequest>()
                .eq(HrLeaveRequest::getTenantId, tenantId)
                .eq(HrLeaveRequest::getEmployeeId, employeeId)
                .in(HrLeaveRequest::getStatus, List.of("SUBMITTED", "APPROVED"))
                .le(HrLeaveRequest::getStartDate, end)
                .ge(HrLeaveRequest::getEndDate, start));
        if (overlap > 0) {
            throw new BusinessException(409, "与已有休假申请日期重叠");
        }
        HrLeaveRequest leave = new HrLeaveRequest();
        leave.setTenantId(tenantId);
        leave.setEmployeeId(employeeId);
        leave.setLeaveType(request.getLeaveType());
        leave.setStartDate(start);
        leave.setEndDate(end);
        leave.setDays(days);
        leave.setReason(request.getReason());
        leave.setStatus("SUBMITTED");
        leave.setSourceActionId(request.getActionId());
        leave.setPeriod(start.toString().substring(0, 7));
        leave.setVersion(0);
        leave.setDeleted(0);
        leave.setCreateBy(actor.username());
        leave.setUpdateBy(actor.username());
        leave.setApprovalModelVersionId(modelVersionId);
        leave.setApprovalApplicantUserId(actor.userId());
        leave.setApprovalOrganizationId(employment.getDepartmentId());
        leave.setApprovalEmployeeUserId(activeEmployeeUser(tenantId, employeeId));
        leave.setApprovalManagerUserId(effectiveManager(tenantId, employment));
        leave.setApprovalLegalEntityCode(employment.getLegalEntityCode());
        if (leave.getApprovalOrganizationId() == null || leave.getApprovalOrganizationId() <= 0
                || !StringUtils.hasText(leave.getApprovalLegalEntityCode())) {
            throw new BusinessException(409, "请先补齐员工的雇佣组织与法人");
        }
        leaveMapper.insert(leave);
        return leave;
    }

    private Long publishedLeaveModel(Long tenantId) {
        R<HrWorkflowClient.PublishedModel> response;
        try {
            response = workflowClient.currentModel(tenantId, HrLeaveApprovalIntent.MODEL_CATEGORY);
        } catch (FeignException exception) {
            throw new BusinessException(503, "专用休假模型暂时无法读取");
        }
        HrWorkflowClient.PublishedModel model = response == null ? null : response.getData();
        if (response == null || response.getCode() != 200 || model == null || model.id() == null || model.id() <= 0
                || !HrLeaveApprovalIntent.MODEL_KEY.equals(model.modelKey())
                || !HrLeaveApprovalIntent.MODEL_CATEGORY.equals(model.category()) || !"PUBLISHED".equals(model.status())) {
            throw new BusinessException(503, "缺少可用于新申请的已发布休假模型");
        }
        return model.id();
    }

    private HrLeaveRequest startLeaveApproval(ServiceRequestIdentity actor, HrLeaveRequest leave) {
        HrWorkflowClient.StartRequest startRequest = new HrWorkflowClient.StartRequest();
        startRequest.setRequestId(leaveWorkflowRequestId(leave));
        startRequest.setTenantId(actor.tenantId());
        startRequest.setModelVersionId(leave.getApprovalModelVersionId());
        startRequest.setBusinessType(LEAVE_TYPE);
        startRequest.setBusinessKey(String.valueOf(leave.getId()));
        startRequest.setStartUserId(leave.getApprovalApplicantUserId());
        startRequest.setStartUserName(actor.username());
        startRequest.setTitle("休假申请 " + leave.getStartDate() + " 至 " + leave.getEndDate());
        startRequest.setLeaveApproval(leaveIntent(leave));
        R<HrWorkflowClient.StartResponse> response = null;
        try {
            response = workflowClient.start(actor.tenantId(), startRequest);
        } catch (FeignException exception) {
            log.warn("休假审批启动待核对 tenantId={} leaveId={} status={}",
                    actor.tenantId(), leave.getId(), exception.status());
        }
        HrWorkflowClient.StartResponse result = response == null ? null : response.getData();
        if (response != null && response.getCode() == 200 && result != null
                && startRequest.getRequestId().equals(result.getRequestId()) && LEAVE_TYPE.equals(result.getBusinessType())
                && startRequest.getBusinessKey().equals(result.getBusinessKey()) && StringUtils.hasText(result.getProcessInstanceId())) {
            return recordLeaveStart(actor.tenantId(), leave.getId(), result.getProcessInstanceId(), null);
        }
        int failure = response != null && response.getCode() != 200 ? response.getCode() : 503;
        return recordLeaveStart(actor.tenantId(), leave.getId(), null, failure);
    }

    private HrLeaveRequest recordLeaveStart(Long tenantId, Long leaveId, String processId, Integer failure) {
        return Objects.requireNonNull(approvalTransaction().execute(transaction -> {
            HrLeaveRequest current = requireLeave(tenantId, leaveId, true);
            if (!isAwaitingStart(current)) {
                if (processId != null && !processId.equals(current.getApprovalRef())) {
                    throw new BusinessException(409, "同一休假申请关联了不同的审批实例");
                }
                return current;
            }
            if (processId != null || !Objects.equals(failure, current.getApprovalStartErrorCode())) {
                current.setApprovalRef(processId);
                current.setApprovalStartErrorCode(failure);
                updateLeave(current);
                recordLeaveMetric(processId == null ? "start_failed" : "started");
            }
            return current;
        }));
    }

    private boolean isAwaitingStart(HrLeaveRequest leave) {
        return leave.getApprovalModelVersionId() != null && !StringUtils.hasText(leave.getApprovalRef())
                && "SUBMITTED".equals(leave.getStatus());
    }

    private HrLeaveRequest findLeaveByAction(Long tenantId, String actionId) {
        return leaveMapper.selectOne(new LambdaQueryWrapper<HrLeaveRequest>()
                .eq(HrLeaveRequest::getTenantId, tenantId).eq(HrLeaveRequest::getSourceActionId, actionId));
    }

    private HrLeaveRequest requireLeave(Long tenantId, Long id, boolean lock) {
        LambdaQueryWrapper<HrLeaveRequest> query = new LambdaQueryWrapper<HrLeaveRequest>()
                .eq(HrLeaveRequest::getTenantId, tenantId).eq(HrLeaveRequest::getId, id)
                .last(lock, "FOR UPDATE");
        HrLeaveRequest leave = leaveMapper.selectOne(query);
        if (leave == null) {
            throw new BusinessException(404, "休假申请不存在");
        }
        return leave;
    }

    private TransactionTemplate approvalTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction;
    }

    private HrLeaveApprovalIntent leaveIntent(HrLeaveRequest leave) {
        return new HrLeaveApprovalIntent(leave.getApprovalOrganizationId(), leave.getApprovalEmployeeUserId(),
                leave.getApprovalManagerUserId(), leave.getApprovalLegalEntityCode());
    }

    private String leaveWorkflowRequestId(HrLeaveRequest leave) {
        return "HR-LEAVE-" + leave.getId();
    }

    /** {@inheritDoc} */
    @Override
    public List<HrDtos.LeaveView> leaves(Long employeeId) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        requireScopedEmployee(tenantId, employeeId);
        return leaveMapper.selectList(new LambdaQueryWrapper<HrLeaveRequest>()
                        .eq(HrLeaveRequest::getTenantId, tenantId)
                        .eq(HrLeaveRequest::getEmployeeId, employeeId)
                        .orderByDesc(HrLeaveRequest::getId))
                .stream().map(this::leaveView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleCompletion(HrWorkflowClient.ProcessCompletedEvent event) {
        if (event == null || event.getTenantId() == null
                || !LEAVE_TYPE.equals(event.getBusinessType())) {
            return;
        }
        Long tenantId = event.getTenantId();
        ServiceIdentityContext.set(new ServiceRequestIdentity(0L, tenantId, "workflow-event"));
        try {
            Long leaveId;
            try {
                leaveId = Long.valueOf(event.getBusinessKey());
            } catch (NumberFormatException exception) {
                return;
            }
            HrLeaveRequest leave = leaveMapper.selectOne(
                    new LambdaQueryWrapper<HrLeaveRequest>()
                            .eq(HrLeaveRequest::getTenantId, tenantId)
                            .eq(HrLeaveRequest::getId, leaveId)
                            .last("FOR UPDATE"));
            if (leave == null) {
                return;
            }
            verifyLeaveReceipt(leave, event);
            if (!"SUBMITTED".equals(leave.getStatus())) {
                if (event.getEventId() != null && event.getEventId().equals(leave.getApprovalDecisionEventId())) {
                    recordLeaveMetric("replayed");
                }
                return;
            }
            if ("APPROVED".equals(event.getResult())) {
                deductLeaveDays(tenantId, leave);
                leave.setStatus("APPROVED");
            } else if ("CANCELLED".equals(event.getResult()) && leave.getApprovalModelVersionId() != null) {
                leave.setStatus("CANCELLED");
            } else {
                leave.setStatus("REJECTED");
            }
            if (event.getLeaveApproval() != null) {
                leave.setApprovalRef(event.getProcessInstanceId());
                leave.setApprovalDecisionUserId(event.getLeaveApproval().actorUserId());
                leave.setApprovalStartErrorCode(null);
            }
            leave.setApprovalDecisionEventId(event.getEventId());
            leave.setUpdateBy("workflow-event");
            updateLeave(leave);
            recordLeaveMetric(leave.getStatus().toLowerCase(java.util.Locale.ROOT));
        } finally {
            ServiceIdentityContext.clear();
        }
    }

    private void verifyLeaveReceipt(HrLeaveRequest leave, HrWorkflowClient.ProcessCompletedEvent event) {
        HrLeaveApprovalIntent.Receipt receipt = event.getLeaveApproval();
        if (leave.getApprovalRef() != null && !leave.getApprovalRef().equals(event.getProcessInstanceId())) {
            throw new BusinessException(409, "休假审批回执与原流程实例不一致");
        }
        if (leave.getApprovalModelVersionId() == null) {
            if (receipt != null || !StringUtils.hasText(leave.getApprovalRef())) {
                throw new BusinessException(409, "历史休假回执缺少原流程实例");
            }
            return;
        }
        boolean cancelled = "CANCELLED".equals(event.getResult());
        String snapshotHash = leaveIntent(leave).checkedHash(LEAVE_TYPE, String.valueOf(leave.getId()));
        if (receipt == null || !leaveWorkflowRequestId(leave).equals(receipt.requestId())
                || !leave.getApprovalModelVersionId().equals(receipt.modelVersionId())
                || !leave.getApprovalApplicantUserId().equals(receipt.applicantUserId())
                || !snapshotHash.equals(receipt.snapshotHash()) || receipt.actorUserId() == null || receipt.actorUserId() <= 0
                || cancelled != receipt.actorUserId().equals(leave.getApprovalApplicantUserId())
                || (!cancelled && receipt.actorUserId().equals(leave.getApprovalEmployeeUserId()))) {
            throw new BusinessException(409, "休假审批回执与原申请归属、版本或操作人不一致");
        }
    }

    private void updateLeave(HrLeaveRequest leave) {
        if (leaveMapper.updateById(leave) != 1) {
            throw new BusinessException(409, "休假审批状态更新冲突");
        }
    }

    private void recordLeaveMetric(String result) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    Metrics.counter("omni.hr.leave.workflow", "result", result).increment();
                }
            });
        }
    }

    private void deductLeaveDays(Long tenantId, HrLeaveRequest leave) {
        HrLeaveBalance balance = balanceMapper.selectOne(
                new LambdaQueryWrapper<HrLeaveBalance>()
                        .eq(HrLeaveBalance::getTenantId, tenantId)
                        .eq(HrLeaveBalance::getEmployeeId, leave.getEmployeeId())
                        .eq(HrLeaveBalance::getLeaveType, leave.getLeaveType())
                        .eq(HrLeaveBalance::getBalanceYear, leave.getStartDate().getYear())
                        .last("FOR UPDATE"));
        if (balance == null) {
            throw new BusinessException(409, "休假余额不存在");
        }
        BigDecimal usedDays = balance.getUsedDays().add(leave.getDays());
        if (usedDays.compareTo(balance.getTotalDays()) > 0) {
            throw new BusinessException(409, "休假余额不足");
        }
        balance.setUsedDays(usedDays);
        balance.setUpdateBy("workflow-event");
        if (balanceMapper.updateById(balance) != 1) {
            throw new BusinessException(409, "休假余额更新冲突");
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public HrDtos.PayrollBatchView importPayroll(HrDtos.PayrollImportRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (!isPayrollManager()) {
            throw new BusinessException(403, "只有 HR 可导入工资批次");
        }
        if (!request.getPeriod().matches("\\d{4}-\\d{2}")) {
            throw new BusinessException(400, "期间格式必须为 yyyy-MM");
        }
        payrollInputService.requireLinkedInput(request);
        List<HrDtos.PayrollLine> sorted = new ArrayList<>(request.getLines());
        sorted.sort((left, right) -> left.getEmployeeNo().compareTo(right.getEmployeeNo()));
        BigDecimal total = BigDecimal.ZERO;
        List<Map<String, String>> canonical = new ArrayList<>();
        for (HrDtos.PayrollLine line : sorted) {
            HrEmployee employee = employeeMapper.selectOne(
                    new LambdaQueryWrapper<HrEmployee>()
                            .eq(HrEmployee::getTenantId, tenantId)
                            .eq(HrEmployee::getEmployeeNo, line.getEmployeeNo())
                            .last("LIMIT 1"));
            if (employee == null) {
                throw new BusinessException(404, "员工不存在: " + line.getEmployeeNo());
            }
            if (request.getApprovedNetAmount() != null) {
                HrEmployment payrollEmployment = employment(tenantId, employee.getId());
                if (payrollEmployment == null || !request.getLegalEntityCode().equals(payrollEmployment.getLegalEntityCode())) {
                    throw new BusinessException(409, "工资人员所属法人和批准批次不一致");
                }
            }
            BigDecimal amount = positive(line.getAmount(), "工资额");
            total = total.add(amount);
            Map<String, String> item = new LinkedHashMap<>();
            item.put("employeeNo", line.getEmployeeNo());
            item.put("amount", amount.toPlainString());
            canonical.add(item);
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(canonical);
        } catch (Exception exception) {
            throw new BusinessException(500, "工资明细序列化失败");
        }
        String sha256 = sha256(json);
        String currency = request.getCurrencyCode() == null ? "CNY" : request.getCurrencyCode();
        BigDecimal approvedNet = request.getApprovedNetAmount() == null ? null
                : ApprovedPayrollNet.withinAccrued(request.getApprovedNetAmount(), total.setScale(2, RoundingMode.HALF_UP));
        HrPayrollBatch existing = payrollMapper.selectOne(
                new LambdaQueryWrapper<HrPayrollBatch>()
                        .eq(HrPayrollBatch::getTenantId, tenantId)
                        .eq(HrPayrollBatch::getBatchKey, request.getBatchKey())
                        .last("LIMIT 1"));
        if (existing != null) {
            existing = payrollMapper.lock(tenantId, existing.getId());
            if (existing == null) {
                throw new BusinessException(409, "工资批次已有变化，请刷新后核对");
            }
            if (existing.getContentSha256().equals(sha256)
                    && existing.getLegalEntityCode().equals(request.getLegalEntityCode())
                    && existing.getPeriod().equals(request.getPeriod())
                    && existing.getCurrencyCode().equals(currency)
                    && Objects.equals(approvedNet, existing.getApprovedNetAmount())
                    && Objects.equals(existing.getInputBatchKey(), request.getInputBatchKey())
                    && Objects.equals(existing.getInputSourceSha256(), request.getInputSourceSha256())
                    && (approvedNet == null && request.getInputBatchKey() == null
                            || existing.getApprovalRef().equals(request.getApprovalRef()))) {
                return payrollView(existing);
            }
            if ("APPROVED".equals(existing.getStatus()) || "HANDED_OFF".equals(existing.getStatus())) {
                throw new BusinessException(409, "已批准的工资原批次不能替换");
            }
            existing.setStatus("DIFFERENCE");
            existing.setFailureMessage("相同批次键内容不一致");
            existing.setUpdateBy(ServiceIdentityContext.require().username());
            payrollMapper.updateById(existing);
            return payrollView(existing);
        }
        HrPayrollBatch batch = new HrPayrollBatch();
        batch.setTenantId(tenantId);
        batch.setLegalEntityCode(request.getLegalEntityCode());
        batch.setBatchKey(request.getBatchKey());
        batch.setPeriod(request.getPeriod());
        batch.setCurrencyCode(currency);
        batch.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));
        batch.setApprovedNetAmount(approvedNet);
        batch.setLineCount(sorted.size());
        batch.setContentSha256(sha256);
        batch.setLinesJson(json);
        batch.setStatus("IMPORTED");
        batch.setApprovalRef(request.getApprovalRef());
        batch.setInputBatchKey(request.getInputBatchKey());
        batch.setInputSourceSha256(request.getInputSourceSha256());
        batch.setVersion(0);
        batch.setDeleted(0);
        batch.setCreateBy(ServiceIdentityContext.require().username());
        batch.setUpdateBy(ServiceIdentityContext.require().username());
        payrollMapper.insert(batch);
        return payrollView(batch);
    }

    /** {@inheritDoc} */
    @Override
    public List<HrDtos.PayrollBatchView> payrollBatches() {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (!isPayrollManager()) {
            throw new BusinessException(403, "只有 HR 可查看工资批次");
        }
        return payrollMapper.selectList(new LambdaQueryWrapper<HrPayrollBatch>()
                        .eq(HrPayrollBatch::getTenantId, tenantId)
                        .orderByDesc(HrPayrollBatch::getId))
                .stream().map(this::payrollView).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public HrDtos.PayrollBatchView approvePayroll(Long id) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        if (!isPayrollManager()) {
            throw new BusinessException(403, "只有 HR 可批准工资批次");
        }
        HrPayrollBatch batch = payrollMapper.lock(tenantId, id);
        if (batch == null) {
            throw new BusinessException(404, "工资批次不存在");
        }
        if ("APPROVED".equals(batch.getStatus()) || "HANDED_OFF".equals(batch.getStatus())) {
            return payrollView(batch);
        }
        if (!"IMPORTED".equals(batch.getStatus())) {
            throw new BusinessException(409, "只有已导入批次可批准");
        }
        batch.setStatus("APPROVED");
        batch.setUpdateBy(ServiceIdentityContext.require().username());
        payrollMapper.updateById(batch);
        return payrollView(batch);
    }

    /** {@inheritDoc} */
    @Override
    public HrDtos.PayrollHandoffView handoffPayroll(
            Long id, HrDtos.PayrollHandoffRequest request) {
        if (!isPayrollManager()) {
            throw new BusinessException(403, "只有 HR 可交接工资批次");
        }
        return payrollHandoffService.handoff(ServiceIdentityContext.require(), id, request.getActionId());
    }

    /** {@inheritDoc} */
    @Override
    public HrDtos.PayrollPaymentStatus payrollPaymentStatus(Long id) {
        if (!isPayrollManager()) {
            throw new BusinessException(403, "只有 HR 可查询工资批次付款状态");
        }
        return payrollHandoffService.paymentStatus(ServiceIdentityContext.require(), id);
    }

    private HrEmployee requireScopedEmployee(Long tenantId, Long employeeId) {
        HrEmployee employee = employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, tenantId)
                .eq(HrEmployee::getId, employeeId)
                .last("LIMIT 1"));
        if (employee == null) {
            throw new BusinessException(404, "员工不存在");
        }
        if (isHr()) {
            return employee;
        }
        Long userId = ServiceIdentityContext.require().userId();
        Long selfId = selfEmployeeId(tenantId, userId);
        if (employeeId.equals(selfId)) {
            return employee;
        }
        HrEmployment employment = employmentMapper.selectOne(
                new LambdaQueryWrapper<HrEmployment>()
                        .eq(HrEmployment::getTenantId, tenantId)
                        .eq(HrEmployment::getEmployeeId, employeeId)
                        .last("LIMIT 1"));
        if (employment != null && userId.equals(employment.getManagerUserId())) {
            return employee;
        }
        throw new BusinessException(403, "无权访问该员工");
    }

    private void requireActiveEmployee(Long tenantId, Long employeeId) {
        HrEmployee employee = employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                .eq(HrEmployee::getTenantId, tenantId)
                .eq(HrEmployee::getId, employeeId)
                .last("LIMIT 1"));
        if (employee == null) {
            throw new BusinessException(404, "员工不存在");
        }
    }

    private HrEmployment requireActiveEmployment(Long tenantId, Long employeeId, LocalDate date) {
        HrEmployment employment = employment(tenantId, employeeId);
        if (employment == null || !"ACTIVE".equals(employment.getEmploymentStatus())) {
            throw new BusinessException(409, "员工已离职");
        }
        if (employment.getLeaveDate() != null && date.isAfter(employment.getLeaveDate())) {
            throw new BusinessException(409, "超过员工离职截止日期");
        }
        return employment;
    }

    private HrEmployment employment(Long tenantId, Long employeeId) {
        return employmentMapper.selectOne(new LambdaQueryWrapper<HrEmployment>()
                .eq(HrEmployment::getTenantId, tenantId).eq(HrEmployment::getEmployeeId, employeeId));
    }

    private Long activeEmployeeUser(Long tenantId, Long employeeId) {
        HrAccountMapping mapping = mappingMapper.selectOne(new LambdaQueryWrapper<HrAccountMapping>()
                .eq(HrAccountMapping::getTenantId, tenantId).eq(HrAccountMapping::getEmployeeId, employeeId)
                .eq(HrAccountMapping::getStatus, "ACTIVE"));
        return mapping == null ? null : mapping.getUserId();
    }

    private Long effectiveManager(Long tenantId, HrEmployment reportingLine) {
        Long managerUserId = reportingLine.getManagerUserId();
        Long managerEmployeeId = managerUserId == null ? null : selfEmployeeId(tenantId, managerUserId);
        if (managerEmployeeId == null) {
            return null;
        }
        ServiceDataScopeContext.ScopeInfo previous = ServiceDataScopeContext.get();
        ServiceDataScopeContext.set(new ServiceDataScopeContext.ScopeInfo(
                0L, tenantId, "internal:hr:manager-lookup", null, "ALL", Set.of(), 0L));
        try {
            HrEmployment manager = employment(tenantId, managerEmployeeId);
            LocalDate today = LocalDate.now();
            if (manager == null || !"ACTIVE".equals(manager.getEmploymentStatus())
                    || (manager.getHireDate() != null && today.isBefore(manager.getHireDate()))
                    || (manager.getLeaveDate() != null && today.isAfter(manager.getLeaveDate()))
                    || !Objects.equals(reportingLine.getDepartmentId(), manager.getDepartmentId())
                    || !Objects.equals(reportingLine.getLegalEntityCode(), manager.getLegalEntityCode())) {
                return null;
            }
            HrEmployee employee = employeeMapper.selectOne(new LambdaQueryWrapper<HrEmployee>()
                    .eq(HrEmployee::getTenantId, tenantId).eq(HrEmployee::getId, managerEmployeeId));
            return employee != null && "ACTIVE".equals(employee.getStatus()) ? managerUserId : null;
        } finally {
            if (previous == null) {
                ServiceDataScopeContext.clear();
            } else {
                ServiceDataScopeContext.set(previous);
            }
        }
    }

    private Long selfEmployeeId(Long tenantId, Long userId) {
        HrAccountMapping mapping = mappingMapper.selectOne(
                new LambdaQueryWrapper<HrAccountMapping>()
                        .eq(HrAccountMapping::getTenantId, tenantId)
                        .eq(HrAccountMapping::getUserId, userId)
                        .eq(HrAccountMapping::getStatus, "ACTIVE")
                        .last("LIMIT 1"));
        return mapping == null ? null : mapping.getEmployeeId();
    }

    private boolean isHr() {
        return hasAuthority("ROLE_HR_ADMIN") || hasAuthority("ROLE_SUPER_ADMIN")
                || hasAuthority("hr:employee:sensitive");
    }

    private boolean isPayrollManager() {
        return isHr() || hasAuthority("hr:payroll:manage");
    }

    private boolean hasAuthority(String code) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> code.equals(authority.getAuthority()));
    }

    private HrDtos.EmployeeView employeeView(Long tenantId, HrEmployee employee) {
        HrEmployment employment = employmentMapper.selectOne(
                new LambdaQueryWrapper<HrEmployment>()
                        .eq(HrEmployment::getTenantId, tenantId)
                        .eq(HrEmployment::getEmployeeId, employee.getId())
                        .last("LIMIT 1"));
        HrAccountMapping mapping = mappingMapper.selectOne(
                new LambdaQueryWrapper<HrAccountMapping>()
                        .eq(HrAccountMapping::getTenantId, tenantId)
                        .eq(HrAccountMapping::getEmployeeId, employee.getId())
                        .last("LIMIT 1"));
        boolean sensitive = isHr() || hasAuthority("hr:employee:sensitive");
        HrDtos.EmployeeView view = new HrDtos.EmployeeView();
        view.setId(employee.getId());
        view.setEmployeeNo(employee.getEmployeeNo());
        view.setEmployeeName(employee.getEmployeeName());
        view.setGender(employee.getGender());
        view.setStatus(employee.getStatus());
        if (employment != null) {
            view.setLegalEntityCode(employment.getLegalEntityCode());
            view.setDepartmentId(employment.getDepartmentId());
            view.setPositionName(employment.getPositionName());
            view.setManagerUserId(employment.getManagerUserId());
            view.setHireDate(employment.getHireDate() == null ? null
                    : employment.getHireDate().toString());
            view.setLeaveDate(employment.getLeaveDate() == null ? null
                    : employment.getLeaveDate().toString());
            view.setBaseSalary(sensitive && employment.getBaseSalary() != null
                    ? employment.getBaseSalary().toPlainString() : null);
        }
        view.setUserId(mapping == null ? null : mapping.getUserId());
        view.setIdNumber(sensitive ? employee.getIdNumber() : null);
        view.setPhone(sensitive ? employee.getPhone() : null);
        view.setEmail(sensitive ? employee.getEmail() : null);
        view.setBankAccount(sensitive ? employee.getBankAccount() : null);
        return view;
    }

    private HrDtos.AttendanceView attendanceView(HrAttendance attendance) {
        HrDtos.AttendanceView view = new HrDtos.AttendanceView();
        view.setId(attendance.getId());
        view.setEmployeeId(attendance.getEmployeeId());
        view.setWorkDate(attendance.getWorkDate().toString());
        view.setClockIn(attendance.getClockIn());
        view.setClockOut(attendance.getClockOut());
        view.setHours(attendance.getHours().toPlainString());
        view.setStatus(attendance.getStatus());
        return view;
    }

    private HrDtos.BalanceView balanceView(HrLeaveBalance balance) {
        HrDtos.BalanceView view = new HrDtos.BalanceView();
        view.setId(balance.getId());
        view.setEmployeeId(balance.getEmployeeId());
        view.setLeaveType(balance.getLeaveType());
        view.setBalanceYear(balance.getBalanceYear());
        view.setTotalDays(balance.getTotalDays().toPlainString());
        view.setUsedDays(balance.getUsedDays().toPlainString());
        view.setRemainingDays(balance.getTotalDays().subtract(balance.getUsedDays())
                .toPlainString());
        return view;
    }

    private HrDtos.LeaveView leaveView(HrLeaveRequest leave) {
        HrDtos.LeaveView view = new HrDtos.LeaveView();
        view.setId(leave.getId());
        view.setEmployeeId(leave.getEmployeeId());
        view.setLeaveType(leave.getLeaveType());
        view.setStartDate(leave.getStartDate().toString());
        view.setEndDate(leave.getEndDate().toString());
        view.setDays(leave.getDays().toPlainString());
        view.setStatus(leave.getStatus());
        view.setApprovalRef(leave.getApprovalRef());
        view.setApprovalModelVersionId(leave.getApprovalModelVersionId());
        view.setApprovalStartErrorCode(leave.getApprovalStartErrorCode());
        view.setApprovalRetryable(isAwaitingStart(leave)
                && ServiceIdentityContext.require().userId().equals(leave.getApprovalApplicantUserId()));
        view.setReason(leave.getReason());
        return view;
    }

    private HrDtos.PayrollBatchView payrollView(HrPayrollBatch batch) {
        HrDtos.PayrollBatchView view = new HrDtos.PayrollBatchView();
        view.setId(batch.getId());
        view.setBatchKey(batch.getBatchKey());
        view.setPeriod(batch.getPeriod());
        view.setCurrencyCode(batch.getCurrencyCode());
        view.setTotalAmount(batch.getTotalAmount().toPlainString());
        view.setApprovedNetAmount(batch.getApprovedNetAmount() == null ? null : batch.getApprovedNetAmount().toPlainString());
        view.setInputBatchKey(batch.getInputBatchKey());
        view.setInputSourceSha256(batch.getInputSourceSha256());
        view.setLineCount(batch.getLineCount());
        view.setContentSha256(batch.getContentSha256());
        view.setStatus(batch.getStatus());
        view.setApprovalRef(batch.getApprovalRef());
        view.setHandoffActionId(batch.getHandoffActionId());
        view.setVoucherId(batch.getVoucherId());
        view.setFailureMessage(batch.getFailureMessage());
        return view;
    }

    private void requireUser(Long tenantId, Long userId) {
        R<InternalUserDTO> response = authInternalClient.getUser(userId, tenantId);
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(404, "账号不存在或不属于当前租户");
        }
    }

    private void requireOrg(Long tenantId, Long orgId) {
        R<InternalOrgDTO> response = authInternalClient.getOrg(orgId, tenantId);
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            throw new BusinessException(404, "组织不存在或不属于当前租户");
        }
    }

    private String sha256(String value) {
        try {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("摘要计算失败", exception);
        }
    }

    private LocalDate parseDate(String value, String label) {
        try {
            return LocalDate.parse(value);
        } catch (Exception exception) {
            throw new BusinessException(400, label + "格式必须为 yyyy-MM-dd");
        }
    }

    private LocalDate parseOptionalDate(String value, String label) {
        return value == null || value.isBlank() ? null : parseDate(value, label);
    }

    private BigDecimal positive(String value, String label) {
        BigDecimal parsed = decimal(value, label);
        if (parsed.signum() <= 0) {
            throw new BusinessException(400, label + "必须为正数");
        }
        return parsed.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal nonNegative(String value, String label) {
        BigDecimal parsed = decimal(value, label);
        if (parsed.signum() < 0) {
            throw new BusinessException(400, label + "不能为负数");
        }
        return parsed.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal decimal(String value, String label) {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new BusinessException(400, label + "格式无效");
        }
    }
}
