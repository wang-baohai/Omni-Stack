package com.omni.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 项目域请求与视图。
 *
 * @author Omni-Stack Team
 */
public final class ProjectDtos {

    private ProjectDtos() {
    }

    /** 项目的权威归属与当前状态。 */
    public record ProjectScope(Long tenantId, Long projectId, String legalEntityCode,
                               String currencyCode, String status) {
    }

    /** 创建项目请求。 */
    @Data
    public static class ProjectCreateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 64)
        private String projectCode;
        @NotBlank
        @Size(max = 200)
        private String projectName;
        @NotBlank
        @Size(max = 64)
        private String legalEntityCode;
        private Long ownerUserId;
        private Long ownerUnitId;
        @NotBlank
        private String startDate;
        private String endDate;
        @Size(max = 3)
        private String currencyCode;
        @NotBlank
        @Size(max = 128)
        private String requestId;
    }

    /** 项目视图。 */
    @Data
    public static class ProjectView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String projectCode;
        private String projectName;
        private String legalEntityCode;
        private Long ownerUserId;
        private Long ownerUnitId;
        private String startDate;
        private String endDate;
        private String status;
        private String currencyCode;
    }

    /** 成员请求。 */
    @Data
    public static class MemberRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotNull
        private Long userId;
        @Size(max = 32)
        private String memberRole;
    }

    /** 任务请求。 */
    @Data
    public static class TaskRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 64)
        private String taskCode;
        @NotBlank
        @Size(max = 200)
        private String taskName;
        private Long assigneeUserId;
        @NotBlank
        private String plannedHours;
    }

    /** 任务视图。 */
    @Data
    public static class TaskView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long projectId;
        private String taskCode;
        private String taskName;
        private Long assigneeUserId;
        private String plannedHours;
        private String status;
    }

    /** 预算请求。 */
    @Data
    public static class BudgetRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        private String budgetAmount;
        @NotBlank
        @Size(max = 64)
        private String approvedBy;
        @Size(max = 3)
        private String currencyCode;
    }

    /** 预算视图。 */
    @Data
    public static class BudgetView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long projectId;
        private Integer versionNo;
        private String budgetAmount;
        private String currencyCode;
        private String approvedBy;
        private String status;
    }

    /** 工时创建请求。 */
    @Data
    public static class TimesheetCreateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotNull
        private Long projectId;
        @NotNull
        private Long taskId;
        @NotBlank
        private String workDate;
        @NotBlank
        private String hours;
        @Size(max = 500)
        private String description;
    }

    /** 工时确认请求。 */
    @Data
    public static class TimesheetConfirmRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        private String ratePerHour;
    }

    /** 工时退回请求。 */
    @Data
    public static class TimesheetReturnRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        @Size(max = 500)
        private String reason;
    }

    /** 工时视图。 */
    @Data
    public static class TimesheetView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long projectId;
        private Long taskId;
        private Long userId;
        private String workDate;
        private String hours;
        private String status;
        private String ratePerHour;
        private String amount;
        private String confirmActionId;
        private String returnedReason;
    }

    /** 确认工时费用行（C-17）。 */
    @Data
    public static class ConfirmedTimesheetView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long projectId;
        private Long taskId;
        private Long userId;
        private String workDate;
        private String hours;
        private String ratePerHour;
        private String amount;
        private String confirmActionId;
    }

    /** 确认工时列表。 */
    @Data
    public static class ConfirmedTimesheetList implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String period;
        private List<ConfirmedTimesheetView> items;
    }
}
