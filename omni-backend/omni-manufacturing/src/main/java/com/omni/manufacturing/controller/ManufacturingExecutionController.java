package com.omni.manufacturing.controller;

import com.omni.common.core.result.R;
import com.omni.manufacturing.dto.ManufacturingExecutionDtos;
import com.omni.manufacturing.service.ManufacturingExecutionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 工单执行控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/manufacturing/work-orders")
@RequiredArgsConstructor
public class ManufacturingExecutionController {

    private final ManufacturingExecutionService executionService;

    /**
     * 查询工单执行列表。
     *
     * @return 工单列表
     */
    @GetMapping
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingExecutionDtos.WorkOrderView>> workOrders() {
        return R.ok(executionService.workOrders());
    }

    /**
     * 待处理物料动作队列。
     *
     * @return 待处理列表
     */
    @GetMapping("/pending-materials")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingExecutionDtos.MaterialActionView>> pendingMaterials() {
        return R.ok(executionService.pendingMaterials());
    }

    /**
     * 查询工单执行详情。
     *
     * @param id 工单 ID
     * @return 工单详情
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<ManufacturingExecutionDtos.WorkOrderView> workOrder(
            @PathVariable @Positive Long id) {
        return R.ok(executionService.workOrder(id));
    }

    /**
     * 下达工单并快照工艺。
     *
     * @param id 工单 ID
     * @param request 下达请求
     * @return 工单详情
     */
    @PostMapping("/{id}/release")
    @PreAuthorize("hasAuthority('manufacturing:work-order:release')")
    public R<ManufacturingExecutionDtos.WorkOrderView> release(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingExecutionDtos.ReleaseRequest request) {
        return R.ok(executionService.release(id, request));
    }

    /**
     * 工单领料。
     *
     * @param id 工单 ID
     * @param request 领料请求
     * @return 工单详情
     */
    @PostMapping("/{id}/issues")
    @PreAuthorize("hasAuthority('manufacturing:work-order:issue')")
    public R<ManufacturingExecutionDtos.WorkOrderView> issue(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingExecutionDtos.IssueRequest request) {
        return R.ok(executionService.issue(id, request));
    }

    /**
     * 工单退料。
     *
     * @param id 工单 ID
     * @param request 退料请求
     * @return 工单详情
     */
    @PostMapping("/{id}/returns")
    @PreAuthorize("hasAuthority('manufacturing:work-order:return')")
    public R<ManufacturingExecutionDtos.WorkOrderView> returnMaterials(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingExecutionDtos.ReturnRequest request) {
        return R.ok(executionService.returnMaterials(id, request));
    }

    /**
     * 重试待处理物料动作。
     *
     * @param id 工单 ID
     * @param actionId 物料动作 ID
     * @return 物料动作
     */
    @PostMapping("/{id}/material-actions/{actionId}/retry")
    @PreAuthorize("hasAuthority('manufacturing:work-order:issue')")
    public R<ManufacturingExecutionDtos.MaterialActionView> retryMaterial(
            @PathVariable @Positive Long id,
            @PathVariable @Positive Long actionId) {
        return R.ok(executionService.retryMaterial(id, actionId));
    }

    /**
     * 确认工序。
     *
     * @param id 工单 ID
     * @param operationId 工序 ID
     * @param request 确认请求
     * @return 工序视图
     */
    @PostMapping("/{id}/operations/{operationId}/confirm")
    @PreAuthorize("hasAuthority('manufacturing:work-order:confirm-operation')")
    public R<ManufacturingExecutionDtos.OperationView> confirmOperation(
            @PathVariable @Positive Long id,
            @PathVariable @Positive Long operationId,
            @Valid @RequestBody ManufacturingExecutionDtos.OperationConfirmRequest request) {
        return R.ok(executionService.confirmOperation(id, operationId, request));
    }

    /**
     * 质检判定。
     *
     * @param id 工单 ID
     * @param request 质检请求
     * @return 质检视图
     */
    @PostMapping("/{id}/qc-results")
    @PreAuthorize("hasAuthority('manufacturing:qc:judge')")
    public R<ManufacturingExecutionDtos.QcResultView> qc(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingExecutionDtos.QcRequest request) {
        return R.ok(executionService.qc(id, request));
    }

    /**
     * 完工入库。
     *
     * @param id 工单 ID
     * @param request 完工请求
     * @return 完工视图
     */
    @PostMapping("/{id}/completions")
    @PreAuthorize("hasAuthority('manufacturing:work-order:complete')")
    public R<ManufacturingExecutionDtos.CompletionView> complete(
            @PathVariable @Positive Long id,
            @Valid @RequestBody ManufacturingExecutionDtos.CompletionRequest request) {
        return R.ok(executionService.complete(id, request));
    }

    /**
     * 查询批次谱系。
     *
     * @param id 工单 ID
     * @return 谱系列表
     */
    @GetMapping("/{id}/genealogy")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<List<ManufacturingExecutionDtos.GenealogyView>> genealogy(
            @PathVariable @Positive Long id) {
        return R.ok(executionService.genealogy(id));
    }

    /**
     * 查询工单成本追踪。
     *
     * @param id 工单 ID
     * @return 成本追踪
     */
    @GetMapping("/{id}/costs")
    @PreAuthorize("hasAuthority('manufacturing:read')")
    public R<ManufacturingExecutionDtos.CostTraceView> costs(
            @PathVariable @Positive Long id) {
        return R.ok(executionService.costTrace(id));
    }

    /** 以原工序的成本记录补计或重试过账。 */
    @PostMapping("/{id}/operation-costs/{collectionId}/retry")
    @PreAuthorize("hasAuthority('manufacturing:work-order:confirm-operation')")
    public R<ManufacturingExecutionDtos.CostCollectionView> retryOperationCost(
            @PathVariable @Positive Long id, @PathVariable @Positive Long collectionId) {
        return R.ok(executionService.retryOperationCost(id, collectionId));
    }

    /**
     * 重试待处理成本分配。
     *
     * @param id 工单 ID
     * @param allocationId 分配 ID
     * @return 分配视图
     */
    @PostMapping("/{id}/cost-allocations/{allocationId}/retry")
    @PreAuthorize("hasAuthority('manufacturing:work-order:complete')")
    public R<ManufacturingExecutionDtos.CostAllocationView> retryAllocation(
            @PathVariable @Positive Long id,
            @PathVariable @Positive Long allocationId) {
        return R.ok(executionService.retryAllocation(id, allocationId));
    }
}
