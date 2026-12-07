package com.omni.manufacturing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * 工单执行请求与视图。
 *
 * @author Omni-Stack Team
 */
public final class ManufacturingExecutionDtos {

    private ManufacturingExecutionDtos() {
    }

    /** 下达请求。 */
    @Data
    public static class ReleaseRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
    }

    /** 领料请求。 */
    @Data
    public static class IssueRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        @Size(max = 64)
        private String warehouseCode;
        @NotEmpty
        @Valid
        private List<MaterialLine> lines;
        @Size(max = 64)
        private String sourceDocumentId;
        @Size(max = 32)
        private String businessDate;
    }

    /** 领料行。 */
    @Data
    public static class MaterialLine implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 64)
        private String componentSkuCode;
        @NotBlank
        private String quantity;
        @Size(max = 64)
        private String batchNo;
    }

    /** 退料请求。 */
    @Data
    public static class ReturnRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        @Size(max = 64)
        private String warehouseCode;
        @NotEmpty
        @Valid
        private List<ReturnLine> lines;
        @Size(max = 64)
        private String sourceDocumentId;
        @Size(max = 32)
        private String businessDate;
    }

    /** 退料行。 */
    @Data
    public static class ReturnLine implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotNull
        private Long materialActionId;
        @NotBlank
        private String quantity;
        @Size(max = 64)
        private String batchNo;
    }

    /** 工序确认请求。 */
    @Data
    public static class OperationConfirmRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        private String confirmedQty;
        @NotBlank
        private String confirmedMinutes;
        private LocalDate businessDate;
    }

    /** 质检请求。 */
    @Data
    public static class QcRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotBlank
        private String inspectedQty;
        @NotBlank
        private String passedQty;
        @NotBlank
        private String failedQty;
        @NotBlank
        @Size(max = 64)
        private String batchNo;
        /** 旧客户端可传阅览标签，独立质检使用认证人。 */
        @Size(max = 64)
        private String inspector;
        @Size(max = 16)
        private String disposition;
        @Size(max = 500)
        private String remark;
    }

    /** 完工请求。 */
    @Data
    public static class CompletionRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotBlank
        @Size(max = 128)
        private String actionId;
        @NotNull
        private Long qcResultId;
        private String unitCost;
        @NotBlank
        @Size(max = 64)
        private String warehouseCode;
        @Size(max = 64)
        private String fgBatchNo;
        private String businessDate;
    }

    /** 工作中心费率请求。 */
    @Data
    public static class RateRequest implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        @NotNull
        private Long workCenterId;
        @NotBlank
        private String ratePerHour;
        @NotBlank
        private String effectiveFrom;
        @NotBlank
        @Size(max = 64)
        private String approvedBy;
        @Size(max = 128)
        private String approvalRef;
    }

    /** 工作中心费率视图。 */
    @Data
    public static class RateView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long workCenterId;
        private String ratePerHour;
        private String effectiveFrom;
        private String approvedBy;
        private String approvalRef;
        private Long registeredByUserId;
        private String status;
    }

    /** 成本归集视图。 */
    @Data
    public static class CostCollectionView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String sourceType;
        private String sourceActionId;
        private String amount;
        private String period;
        private String status;
        private String memo;
        private Long operationId;
        private String operationMinutes;
        private Long rateId;
        private String ratePerHour;
        private String rateApprovalRef;
        private Long voucherId;
        private String postingRuleVersion;
        private String postingFailure;
    }

    /** 成本分配视图。 */
    @Data
    public static class CostAllocationView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long completionId;
        private String sourceActionId;
        private String allocationType;
        private String allocatedAmount;
        private String residualWip;
        private String period;
        private Long voucherId;
        private String status;
        private String failureMessage;
    }

    /** 工单成本追踪视图。 */
    @Data
    public static class CostTraceView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long workOrderId;
        private String workOrderNo;
        private String period;
        private String collectedCost;
        private String allocatedCost;
        private String scrapCost;
        private String endingWip;
        private List<CostCollectionView> collections;
        private List<CostAllocationView> allocations;
    }

    /** 工单执行视图。 */
    @Data
    public static class WorkOrderView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String workOrderNo;
        private String productSkuCode;
        private String productSkuName;
        private String quantity;
        private String completedQty;
        private String failedQty;
        private String status;
        private String dueDate;
        private String bomVersionId;
        private String collectedCost;
        private String allocatedCost;
        private String endingWip;
        private List<IssuePlanView> issuePlans;
        private List<OperationView> operations;
        private List<MaterialActionView> materials;
        private List<QcResultView> qcResults;
        private List<CompletionView> completions;
    }

    /** 领料计划视图。 */
    @Data
    public static class IssuePlanView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long componentSkuId;
        private String componentSkuCode;
        private String componentSkuName;
        private String plannedQty;
        private String issuedQty;
        private String returnedQty;
        private String remainingQty;
        private String unit;
    }

    /** 工序视图。 */
    @Data
    public static class OperationView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Integer operationNo;
        private String operationName;
        private Long workCenterId;
        private String setupMinutes;
        private String runMinutesPerUnit;
        private String status;
        private String confirmedQty;
        private String confirmedMinutes;
        private String confirmedActionId;
    }

    /** 物料动作视图。 */
    @Data
    public static class MaterialActionView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long workOrderId;
        private String actionType;
        private Long componentSkuId;
        private String componentSkuCode;
        private String componentSkuName;
        private String plannedQty;
        private String actualQty;
        private String batchNo;
        private Long movementId;
        private String unitCost;
        private String value;
        private String status;
        private String failureMessage;
        private String sourceActionId;
        private String originalIssueActionId;
        private String batchAllocationStatus;
        private List<MaterialBatchAllocation> batchAllocations;
    }

    /** 库存已确认的领退料分摊回执。 */
    public record MaterialBatchAllocation(Long allocationId, String kind, Long batchId, String batchNo,
                                          String batchSourceActionId, String quantity, String value,
                                          Long originalIssueAllocationId) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 质检视图。 */
    @Data
    public static class QcResultView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private String inspectedQty;
        private String passedQty;
        private String failedQty;
        private String disposition;
        private String batchNo;
        private String inspector;
        private String remark;
        private String sourceActionId;
    }

    /** 完工视图。 */
    @Data
    public static class CompletionView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long qcResultId;
        private String completedQty;
        private String fgBatchNo;
        private String unitCost;
        private String value;
        private Long movementId;
        private String status;
        private String sourceActionId;
    }

    /** 批次谱系视图。 */
    @Data
    public static class GenealogyView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long id;
        private Long completionId;
        private String fgBatchNo;
        private String componentSkuCode;
        private String componentBatchNo;
        private Long componentBatchId;
        private String consumedQty;
        private Long issueMovementId;
        private Long issueAllocationId;
        private String issuedQty;
        private List<BatchReturnSource> returnSources;
    }

    /** 完工时已关联到原批次分摊的实际退料来源。 */
    public record BatchReturnSource(String sourceActionId, Long movementId, Long allocationId,
                                    String quantity) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 在制汇总视图（C-20）。 */
    @Data
    public static class WipSummaryView implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private String period;
        private Long tenantId;
        private String scope;
        private String legalEntityCode;
        private String asOfDate;
        private String basis;
        private String watermark;
        private Integer sourceGapCount;
        private String totalMaterialCost;
        private String totalCollectedCost;
        private String totalAllocatedCost;
        private String totalEndingWip;
        private Integer pendingCostCount;
        private String generatedAt;
        private List<WipLine> lines;
        private List<WipSource> sources;
    }

    /** 在制汇总行。 */
    @Data
    public static class WipLine implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long workOrderId;
        private String workOrderNo;
        private String status;
        private String issuedMaterialCost;
        private String collectedCost;
        private String allocatedCost;
        private String endingWip;
        private Integer pendingCostCount;
    }

    /** 在制原始动作及其在当前截止的归集状态。 */
    public record WipSource(Long workOrderId, String kind, String sourceActionId, String businessDate,
                            String sourcePeriod, String state, String amount) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
    }
}
