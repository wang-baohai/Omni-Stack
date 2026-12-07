package com.omni.hr.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.hr.dto.HrDtos;
import com.omni.hr.dto.PayrollInputDtos;
import com.omni.hr.entity.HrAttendance;
import com.omni.hr.entity.HrEmployee;
import com.omni.hr.entity.HrEmployment;
import com.omni.hr.entity.HrLeaveRequest;
import com.omni.hr.entity.HrPayrollInputBatch;
import com.omni.hr.mapper.HrAttendanceMapper;
import com.omni.hr.mapper.HrEmployeeMapper;
import com.omni.hr.mapper.HrEmploymentMapper;
import com.omni.hr.mapper.HrLeaveRequestMapper;
import com.omni.hr.mapper.HrPayrollInputBatchMapper;
import com.omni.hr.service.PayrollInputService;
import io.micrometer.core.instrument.Metrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 按当前 HR 来源核对和封存工资输入。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollInputServiceImpl implements PayrollInputService {
    private static final int SCHEMA_VERSION = 1;
    private static final BigDecimal ZERO_HOURS = new BigDecimal("0.00");

    private final HrEmploymentMapper employments;
    private final HrEmployeeMapper employees;
    private final HrAttendanceMapper attendance;
    private final HrLeaveRequestMapper leaves;
    private final HrPayrollInputBatchMapper batches;
    private final ObjectMapper json;

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public PayrollInputDtos.Summary preview(String legalEntityCode, String period) {
        return source(ServiceIdentityContext.requireTenantId(), legalEntityCode, YearMonth.parse(period));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PayrollInputDtos.Batch freeze(PayrollInputDtos.Freeze request) {
        var actor = ServiceIdentityContext.require();
        HrPayrollInputBatch existing = findBatch(actor.tenantId(), request.batchKey(), false);
        if (existing != null) {
            return replay(existing, request);
        }
        PayrollInputDtos.Summary reviewed = source(actor.tenantId(), request.legalEntityCode(), YearMonth.parse(request.period()));
        if (!request.sourceSha256().equals(reviewed.sourceSha256())) {
            metric("stale");
            throw new BusinessException(409, "考勤或休假来源已有变化，请重新预览并核对");
        }
        HrPayrollInputBatch batch = new HrPayrollInputBatch();
        batch.setTenantId(actor.tenantId());
        batch.setLegalEntityCode(request.legalEntityCode());
        batch.setPeriodCode(request.period());
        batch.setBatchKey(request.batchKey());
        batch.setSourceSha256(reviewed.sourceSha256());
        batch.setApprovalRef(request.approvalRef());
        batch.setReviewedBy(actor.userId());
        batch.setSummaryJson(json.writeValueAsString(reviewed));
        batch.setCreateBy(actor.username());
        try {
            batches.insert(batch);
        } catch (DuplicateKeyException exception) {
            HrPayrollInputBatch concurrent = findBatch(actor.tenantId(), request.batchKey(), true);
            if (concurrent == null) {
                throw exception;
            }
            return replay(concurrent, request);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                metric("frozen");
                log.info("工资输入批次已封存: batchId={}", batch.getId());
            }
        });
        return new PayrollInputDtos.Batch(batch.getId(), batch.getBatchKey(), batch.getApprovalRef(), batch.getReviewedBy(), reviewed);
    }

    /** {@inheritDoc} */
    @Override
    public List<PayrollInputDtos.Batch> batches(String legalEntityCode, String period) {
        return batches.selectList(new LambdaQueryWrapper<HrPayrollInputBatch>()
                        .eq(HrPayrollInputBatch::getTenantId, ServiceIdentityContext.requireTenantId())
                        .eq(HrPayrollInputBatch::getLegalEntityCode, legalEntityCode)
                        .eq(HrPayrollInputBatch::getPeriodCode, period)
                        .orderByDesc(HrPayrollInputBatch::getId))
                .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    public void requireLinkedInput(HrDtos.PayrollImportRequest request) {
        String inputKey = request.getInputBatchKey();
        String inputSha = request.getInputSourceSha256();
        if (inputKey == null && inputSha == null) {
            return;
        }
        if (inputKey == null || inputSha == null) {
            throw new BusinessException(400, "请同时提供工资输入批次和原摘要");
        }
        HrPayrollInputBatch linked = findBatch(ServiceIdentityContext.requireTenantId(), inputKey, false);
        if (linked == null || !inputSha.equals(linked.getSourceSha256())
                || !request.getLegalEntityCode().equals(linked.getLegalEntityCode())
                || !request.getPeriod().equals(linked.getPeriodCode())) {
            throw new BusinessException(409, "结果批次与已封存的工资输入来源不一致");
        }
        Set<String> reviewedEmployees = view(linked).summary().employees().stream()
                .map(PayrollInputDtos.EmployeeInput::employeeNo).collect(Collectors.toSet());
        Set<String> resultEmployees = request.getLines().stream().map(HrDtos.PayrollLine::getEmployeeNo)
                .collect(Collectors.toSet());
        if (resultEmployees.size() != request.getLines().size()) {
            throw new BusinessException(409, "结果批次存在重复的员工明细");
        }
        if (!reviewedEmployees.containsAll(resultEmployees)) {
            throw new BusinessException(409, "结果批次包含未纳入原工资输入的员工");
        }
    }

    private HrPayrollInputBatch findBatch(Long tenant, String batchKey, boolean lock) {
        return batches.selectOne(new LambdaQueryWrapper<HrPayrollInputBatch>()
                .eq(HrPayrollInputBatch::getTenantId, tenant)
                .eq(HrPayrollInputBatch::getBatchKey, batchKey).last(lock, "FOR UPDATE"));
    }

    private PayrollInputDtos.Batch replay(HrPayrollInputBatch existing, PayrollInputDtos.Freeze request) {
        if (!existing.getLegalEntityCode().equals(request.legalEntityCode())
                || !existing.getPeriodCode().equals(request.period())
                || !existing.getSourceSha256().equals(request.sourceSha256())
                || !existing.getApprovalRef().equals(request.approvalRef())) {
            metric("conflict");
            throw new BusinessException(409, "原工资输入批次的范围、来源或批准依据已不同");
        }
        metric("reused");
        return view(existing);
    }

    private PayrollInputDtos.Batch view(HrPayrollInputBatch batch) {
        return new PayrollInputDtos.Batch(batch.getId(), batch.getBatchKey(), batch.getApprovalRef(), batch.getReviewedBy(),
                json.readValue(batch.getSummaryJson(), PayrollInputDtos.Summary.class));
    }

    private PayrollInputDtos.Summary source(Long tenant, String legalEntity, YearMonth period) {
        LocalDate start = period.atDay(1);
        LocalDate end = period.atEndOfMonth();
        List<HrEmployment> roster = employments.selectList(new LambdaQueryWrapper<HrEmployment>()
                .eq(HrEmployment::getTenantId, tenant)
                .eq(HrEmployment::getLegalEntityCode, legalEntity)
                .le(HrEmployment::getHireDate, end)
                .and(query -> query.isNull(HrEmployment::getLeaveDate).or().ge(HrEmployment::getLeaveDate, start))
                .orderByAsc(HrEmployment::getId));
        if (roster.isEmpty()) {
            throw new BusinessException(409, "该法人在本期间缺少可核对的任职记录");
        }
        List<Long> employeeIds = roster.stream().map(HrEmployment::getEmployeeId).toList();
        Map<Long, HrEmployee> people = employees.selectList(new LambdaQueryWrapper<HrEmployee>()
                        .eq(HrEmployee::getTenantId, tenant).in(HrEmployee::getId, employeeIds))
                .stream().collect(Collectors.toMap(HrEmployee::getId, employee -> employee));
        Map<Long, List<HrAttendance>> workByEmployee = attendance.selectList(new LambdaQueryWrapper<HrAttendance>()
                        .eq(HrAttendance::getTenantId, tenant).in(HrAttendance::getEmployeeId, employeeIds)
                        .between(HrAttendance::getWorkDate, start, end).orderByAsc(HrAttendance::getId))
                .stream().collect(Collectors.groupingBy(HrAttendance::getEmployeeId));
        Map<Long, List<HrLeaveRequest>> leaveByEmployee = leaves.selectList(new LambdaQueryWrapper<HrLeaveRequest>()
                        .eq(HrLeaveRequest::getTenantId, tenant).in(HrLeaveRequest::getEmployeeId, employeeIds)
                        .eq(HrLeaveRequest::getStatus, "APPROVED")
                        .le(HrLeaveRequest::getStartDate, end).ge(HrLeaveRequest::getEndDate, start)
                        .and(query -> query.isNull(HrLeaveRequest::getApprovalLegalEntityCode)
                                .or().eq(HrLeaveRequest::getApprovalLegalEntityCode, legalEntity))
                        .orderByAsc(HrLeaveRequest::getId))
                .stream().collect(Collectors.groupingBy(HrLeaveRequest::getEmployeeId));

        List<PayrollInputDtos.EmployeeInput> rows = new ArrayList<>();
        List<SourceVersion> versions = new ArrayList<>();
        int workRows = 0;
        int leaveRows = 0;
        BigDecimal totalHours = ZERO_HOURS;
        for (HrEmployment employment : roster) {
            Long employeeId = employment.getEmployeeId();
            HrEmployee employee = people.get(employeeId);
            if (employee == null) {
                throw new BusinessException(409, "工资输入存在缺少员工主数据的任职记录");
            }
            LocalDate activeFrom = later(start, employment.getHireDate());
            LocalDate activeThrough = employment.getLeaveDate() == null ? end : earlier(end, employment.getLeaveDate());
            versions.add(new SourceVersion("employment", employment.getId(), employment.getVersion()));
            versions.add(new SourceVersion("employee", employee.getId(), employee.getVersion()));
            Map<String, Integer> attendanceCount = new TreeMap<>();
            BigDecimal hours = ZERO_HOURS;
            for (HrAttendance work : workByEmployee.getOrDefault(employeeId, List.of())) {
                if (!work.getWorkDate().isBefore(activeFrom) && !work.getWorkDate().isAfter(activeThrough)) {
                    workRows++;
                    attendanceCount.merge(work.getStatus(), 1, Integer::sum);
                    versions.add(new SourceVersion("attendance", work.getId(), work.getVersion()));
                    if ("NORMAL".equals(work.getStatus()) || "LATE".equals(work.getStatus())) {
                        hours = hours.add(work.getHours());
                    }
                }
            }
            Map<String, Long> approvedDays = new TreeMap<>();
            for (HrLeaveRequest leave : leaveByEmployee.getOrDefault(employeeId, List.of())) {
                LocalDate from = later(activeFrom, leave.getStartDate());
                LocalDate through = earlier(activeThrough, leave.getEndDate());
                if (!through.isBefore(from)) {
                    leaveRows++;
                    approvedDays.merge(leave.getLeaveType(), ChronoUnit.DAYS.between(from, through) + 1, Long::sum);
                    versions.add(new SourceVersion("leave", leave.getId(), leave.getVersion()));
                }
            }
            Map<String, String> leaveDays = new TreeMap<>();
            approvedDays.forEach((type, days) -> leaveDays.put(type, Long.toString(days)));
            rows.add(new PayrollInputDtos.EmployeeInput(employee.getEmployeeNo(), hours.toPlainString(), attendanceCount, leaveDays));
            totalHours = totalHours.add(hours);
        }
        rows.sort(Comparator.comparing(PayrollInputDtos.EmployeeInput::employeeNo));
        String digest = digest(new ReviewedSource(SCHEMA_VERSION, legalEntity, period.toString(), rows, versions));
        return new PayrollInputDtos.Summary(SCHEMA_VERSION, legalEntity, period.toString(),
                workRows, leaveRows, totalHours.toPlainString(), rows, digest);
    }

    private LocalDate earlier(LocalDate first, LocalDate second) {
        return first.isBefore(second) ? first : second;
    }

    private LocalDate later(LocalDate first, LocalDate second) {
        return first.isAfter(second) ? first : second;
    }

    private String digest(ReviewedSource source) {
        try {
            byte[] content = json.writeValueAsString(source).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private void metric(String result) {
        Metrics.counter("omni.hr.payroll.input.batches", "result", result).increment();
    }

    private record SourceVersion(String source, Long id, Integer version) {
    }

    private record ReviewedSource(int schemaVersion, String legalEntityCode, String period,
                                  List<PayrollInputDtos.EmployeeInput> employees, List<SourceVersion> versions) {
    }
}
