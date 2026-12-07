package com.omni.hr.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * HR 请求与视图。
 *
 * @author Omni-Stack Team
 */
public final class HrDtos {

    private HrDtos() {
    }

    /** 员工创建请求。 */
    @Data
    public static class EmployeeCreateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 64)
        private String employeeNo;
        @NotBlank
        @Size(max = 100)
        private String employeeName;
        @Size(max = 16)
        private String gender;
        private String birthDate;
        @Size(max = 32)
        private String idType;
        @Size(max = 64)
        private String idNumber;
        @Size(max = 32)
        private String phone;
        @Size(max = 128)
        private String email;
        @Size(max = 64)
        private String bankAccount;
        @NotBlank
        @Size(max = 64)
        private String legalEntityCode;
        private Long departmentId;
        @Size(max = 100)
        private String positionName;
        private Long managerUserId;
        @NotBlank
        private String hireDate;
        private String leaveDate;
        private String baseSalary;
        private Long userId;
    }

    /** 员工视图（敏感字段仅授权返回）。 */
    @Data
    public static class EmployeeView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String employeeNo;
        private String employeeName;
        private String gender;
        private String status;
        private String legalEntityCode;
        private Long departmentId;
        private String positionName;
        private Long managerUserId;
        private String hireDate;
        private String leaveDate;
        private Long userId;
        private String idNumber;
        private String phone;
        private String email;
        private String bankAccount;
        private String baseSalary;
    }

    /** 考勤请求。 */
    @Data
    public static class AttendanceRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long employeeId;
        @NotBlank
        private String workDate;
        @Size(max = 8)
        private String clockIn;
        @Size(max = 8)
        private String clockOut;
        @NotBlank
        private String hours;
        @Size(max = 16)
        private String status;
    }

    /** 考勤视图。 */
    @Data
    public static class AttendanceView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long employeeId;
        private String workDate;
        private String clockIn;
        private String clockOut;
        private String hours;
        private String status;
    }

    /** 休假余额初始化请求。 */
    @Data
    public static class BalanceInitRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotNull
        private Long employeeId;
        @NotBlank
        @Size(max = 32)
        private String leaveType;
        @NotNull
        private Integer balanceYear;
        @NotBlank
        private String totalDays;
    }

    /** 休假余额视图。 */
    @Data
    public static class BalanceView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long employeeId;
        private String leaveType;
        private Integer balanceYear;
        private String totalDays;
        private String usedDays;
        private String remainingDays;
    }

    /** 休假提交请求。 */
    @Data
    public static class LeaveSubmitRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        private Long employeeId;
        @NotBlank
        @Size(max = 32)
        private String leaveType;
        @NotBlank
        private String startDate;
        @NotBlank
        private String endDate;
        @Size(max = 500)
        private String reason;
    }

    /** 休假视图。 */
    @Data
    public static class LeaveView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long employeeId;
        private String leaveType;
        private String startDate;
        private String endDate;
        private String days;
        private String status;
        private String approvalRef;
        private Long approvalModelVersionId;
        private Integer approvalStartErrorCode;
        private boolean approvalRetryable;
        private String reason;
    }

    /** 工资导入行。 */
    @Data
    public static class PayrollLine implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 64)
        private String employeeNo;
        @NotBlank
        private String amount;
    }

    /** 工资批次导入请求。 */
    @Data
    public static class PayrollImportRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 64)
        private String batchKey;
        @NotBlank
        @Size(max = 64)
        private String legalEntityCode;
        @NotBlank
        private String period;
        @Size(max = 3)
        private String currencyCode;
        @NotBlank
        @Size(max = 128)
        private String approvalRef;
        @Size(max = 20)
        private String approvedNetAmount;
        @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")
        private String inputBatchKey;
        @Pattern(regexp = "[0-9a-f]{64}")
        private String inputSourceSha256;
        @NotEmpty
        @Valid
        private List<PayrollLine> lines;
    }

    /** 工资批次视图。 */
    @Data
    public static class PayrollBatchView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String batchKey;
        private String period;
        private String currencyCode;
        private String totalAmount;
        private String approvedNetAmount;
        private Integer lineCount;
        private String contentSha256;
        private String status;
        private String approvalRef;
        private String inputBatchKey;
        private String inputSourceSha256;
        private String handoffActionId;
        private Long voucherId;
        private String failureMessage;
    }

    /** 工资交接请求。 */
    @Data
    public static class PayrollHandoffRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
    }

    /** 工资交接视图。 */
    @Data
    public static class PayrollHandoffView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long batchId;
        private String handoffActionId;
        private String totalAmount;
        private String status;
        private Long voucherId;
        private String failureMessage;
    }

    /** HR 工作台可见的原批次付款状态。 */
    public record PayrollPaymentStatus(String batchKey, String status, String approvedNetAmount,
                                      Long accrualVoucherId, Long paymentVoucherId) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
