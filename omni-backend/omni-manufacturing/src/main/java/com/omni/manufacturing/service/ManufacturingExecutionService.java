package com.omni.manufacturing.service;

import com.omni.manufacturing.dto.ManufacturingExecutionDtos;

import java.util.List;

/**
 * 工单执行服务：下达、领退料、工序确认、质检与完工。
 *
 * @author Omni-Stack Team
 */
public interface ManufacturingExecutionService {

    /** 查询工单执行列表。 */
    List<ManufacturingExecutionDtos.WorkOrderView> workOrders();

    /** 查询工单执行详情。 */
    ManufacturingExecutionDtos.WorkOrderView workOrder(Long id);

    /** 下达工单并快照工艺。 */
    ManufacturingExecutionDtos.WorkOrderView release(
            Long id, ManufacturingExecutionDtos.ReleaseRequest request);

    /** 领料，超额拒绝，远端失败保留待处理记录。 */
    ManufacturingExecutionDtos.WorkOrderView issue(
            Long id, ManufacturingExecutionDtos.IssueRequest request);

    /** 退料。 */
    ManufacturingExecutionDtos.WorkOrderView returnMaterials(
            Long id, ManufacturingExecutionDtos.ReturnRequest request);

    /** 重试单条待处理物料动作。 */
    ManufacturingExecutionDtos.MaterialActionView retryMaterial(Long id, Long actionId);

    /** 确认工序。 */
    ManufacturingExecutionDtos.OperationView confirmOperation(
            Long id, Long operationId,
            ManufacturingExecutionDtos.OperationConfirmRequest request);

    /** 质检判定。 */
    ManufacturingExecutionDtos.QcResultView qc(
            Long id, ManufacturingExecutionDtos.QcRequest request);

    /** 完工入库，质检合格量入可用库存并登记批次谱系。 */
    ManufacturingExecutionDtos.CompletionView complete(
            Long id, ManufacturingExecutionDtos.CompletionRequest request);

    /** 查询批次谱系。 */
    List<ManufacturingExecutionDtos.GenealogyView> genealogy(Long id);

    /** 待处理物料动作队列。 */
    List<ManufacturingExecutionDtos.MaterialActionView> pendingMaterials();

    /** 在制材料成本汇总（C-20）。 */
    ManufacturingExecutionDtos.WipSummaryView wipSummary(Long tenantId, String period);

    /** 登记工作中心批准费率。 */
    ManufacturingExecutionDtos.RateView saveRate(ManufacturingExecutionDtos.RateRequest request);

    /** 查询工作中心费率。 */
    List<ManufacturingExecutionDtos.RateView> rates(Long workCenterId);

    /** 查询工单成本追踪。 */
    ManufacturingExecutionDtos.CostTraceView costTrace(Long id);

    /** 按原工序成本动作查询或重试财务过账。 */
    ManufacturingExecutionDtos.CostCollectionView retryOperationCost(Long id, Long collectionId);

    /** 重试待处理的成本分配（P-15）。 */
    ManufacturingExecutionDtos.CostAllocationView retryAllocation(Long id, Long allocationId);
}
