package com.omni.finance.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.omni.common.core.workflow.StocktakeResolutionIntent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 盘点处置的受控业务与审批接口。 */
public final class StocktakeResolutionDtos {

    private StocktakeResolutionDtos() {
    }

    /** 申请人提供责任原因和证据；金额、账户和首证由系统核对。 */
    public record Submit(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}") String actionId,
            @NotNull @PositiveOrZero Integer version,
            @NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{0,31}") String reasonCode,
            @NotBlank @Size(max = 200) String reason,
            @NotBlank @Size(max = 200) String responsibility,
            @NotBlank @Size(max = 128) String evidenceRef,
            @NotNull LocalDate postingDate) {
    }

    /** 查询当前账簿可用的原因分类与去向科目。 */
    public record Reason(String code, String name, String accountCode, String ruleVersion) {
    }

    /** 申请与审批、次证及异常的追踪视图。 */
    public record View(Long id, String actionId, String requestId, Long modelVersionId, String processInstanceId,
                       String status, Long firstVoucherId, Long voucherId, String reasonCode, String reason,
                       String responsibility, String evidenceRef, LocalDate postingDate, String offsetAccountCode,
                       String ruleVersion, Long applicantUserId, Long decisionUserId, String decisionAt,
                       String failureMessage) {
    }

    /** 仅接收 Workflow 信任边界发布的完成结果。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Completion(String eventId, String eventType, Long tenantId, String producer, String businessType,
                             String businessKey, String processInstanceId, String result, LocalDateTime completedTime,
                             StocktakeResolutionIntent.Receipt stocktakeResolution) {
    }
}
