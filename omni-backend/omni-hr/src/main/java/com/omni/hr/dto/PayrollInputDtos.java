package com.omni.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/** 工资交接的 HR 审阅摘要和已封存批次。 */
public final class PayrollInputDtos {
    private PayrollInputDtos() {
    }

    /** 封存从预览取得且已经人工核对的原摘要。 */
    public record Freeze(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}") String batchKey,
                         @NotBlank @Size(max = 64) String legalEntityCode,
                         @NotBlank @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String period,
                         @NotBlank @Pattern(regexp = "[0-9a-f]{64}") String sourceSha256,
                         @NotBlank @Size(max = 128) String approvalRef) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 每人每月的记录时长、考勤状态计数及已审批休假日数。 */
    public record EmployeeInput(String employeeNo, String workedHours, Map<String, Integer> attendanceByStatus,
                                Map<String, String> approvedLeaveDays) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 归一化的交接输入，保留原始记录版本的摘要。 */
    public record Summary(int schemaVersion, String legalEntityCode, String period, int attendanceCount,
                          int approvedLeaveCount, String workedHours, List<EmployeeInput> employees,
                          String sourceSha256) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 可复核的原审批和源摘要。 */
    public record Batch(Long id, String batchKey, String approvalRef, Long reviewedBy, Summary summary)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
