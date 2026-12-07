/**
 * @module api/manufacturing
 * 制造工程、物料计划、工单执行与成本 API。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'

export interface WorkCenterView {
  id: number
  legalEntityCode: string
  workCenterCode: string
  workCenterName: string
  capacityPerDay: string
  status: string
}

export interface BomLineView {
  lineNo: number
  componentSkuId: number
  componentSkuCode: string
  componentSkuName: string
  quantity: string
  unit: string
}

export interface BomView {
  id: number
  legalEntityCode: string
  bomNo: string
  productSkuId: number
  productSkuCode: string
  productSkuName: string
  versionNo: number
  status: string
  effectiveFrom: string
  lines: BomLineView[]
}

export interface PlanLineView {
  id: number
  lineNo: number
  suggestionType: string
  skuCode: string
  skuName: string
  demandQty: string
  availableQty: string
  inTransitQty: string
  shortageQty: string
  suggestedQty: string
  dueDate: string
  status: string
}

export interface PlanView {
  id: number
  runNo: string
  demandFrom: string
  demandTo: string
  status: string
  inputWatermark: string
  lines: PlanLineView[]
  unmappedSupplyWarnings?: string[]
}

export interface MaterialActionView {
  id: number
  actionType: string
  componentSkuCode: string
  componentSkuName: string
  actualQty: string
  batchNo: string | null
  movementId: number | null
  unitCost: string | null
  value: string | null
  status: string
  failureMessage: string | null
  sourceActionId: string
}

export interface OperationView {
  id: number
  operationNo: number
  operationName: string
  status: string
  confirmedQty: string
  confirmedMinutes: string
  confirmedActionId: string | null
}

export interface QcResultView {
  id: number
  inspectedQty: string
  passedQty: string
  failedQty: string
  disposition: string
  batchNo: string
  inspector: string
}

export interface CompletionView {
  id: number
  completedQty: string
  fgBatchNo: string
  unitCost: string
  value: string
  movementId: number | null
  status: string
}

export interface WorkOrderView {
  id: number
  workOrderNo: string
  productSkuCode: string
  productSkuName: string
  quantity: string
  completedQty: string
  status: string
  dueDate: string
  collectedCost: string
  allocatedCost: string
  endingWip: string
  operations: OperationView[]
  materials: MaterialActionView[]
  qcResults: QcResultView[]
  completions: CompletionView[]
}

export interface RateView {
  id: number
  workCenterId: number
  ratePerHour: string
  effectiveFrom: string
  approvedBy: string
  approvalRef: string | null
  status: string
}

export interface CostCollectionView {
  id: number
  sourceType: string
  sourceActionId: string
  amount: string
  period: string
  status: string
  operationId: string | null
  operationMinutes: string | null
  rateId: string | null
  ratePerHour: string | null
  rateApprovalRef: string | null
  voucherId: string | null
  postingRuleVersion: string | null
  postingFailure: string | null
}

export interface CostTraceView {
  workOrderId: number
  workOrderNo: string
  collectedCost: string
  allocatedCost: string
  scrapCost: string
  endingWip: string
  collections: CostCollectionView[]
  allocations: {
    id: number
    allocationType: string
    allocatedAmount: string
    residualWip: string
    status: string
    voucherId: number | null
    failureMessage?: string | null
  }[]
}

export interface GenealogyView {
  id: number
  completionId: number
  fgBatchNo: string
  componentSkuCode: string
  componentBatchNo: string
  componentBatchId?: string | null
  consumedQty: string
  issueMovementId: string | number | null
  issueAllocationId?: string | null
  issuedQty?: string | null
  returnSources?: {
    sourceActionId: string
    movementId: string
    allocationId: string
    quantity: string
  }[] | null
}

export function listWorkCenters() {
  return request.get<ApiResponse<WorkCenterView[]>>('/manufacturing/work-centers')
}

export function listBoms() {
  return request.get<ApiResponse<BomView[]>>('/manufacturing/boms')
}

export interface PlanRunRequest {
  requestId: string
  legalEntityCode: string
  warehouseCode: string
  demandFrom: string
  demandTo: string
}

export function listPlans() {
  return request.get<ApiResponse<PlanView[]>>('/manufacturing/plans')
}

export function runPlan(data: PlanRunRequest) {
  return request.post<ApiResponse<PlanView>>('/manufacturing/plans', data)
}

export function confirmPlan(id: number, actionId: string) {
  return request.post<ApiResponse<PlanView>>(`/manufacturing/plans/${id}/confirm`, { actionId })
}

export function listWorkOrders() {
  return request.get<ApiResponse<WorkOrderView[]>>('/manufacturing/work-orders')
}

export function getWorkOrder(id: number) {
  return request.get<ApiResponse<WorkOrderView>>(`/manufacturing/work-orders/${id}`)
}

export function releaseWorkOrder(id: number, actionId: string) {
  return request.post<ApiResponse<WorkOrderView>>(
    `/manufacturing/work-orders/${id}/release`, { actionId })
}

export interface MaterialLineInput {
  componentSkuCode: string
  quantity: string
  batchNo?: string
}

export function issueMaterials(id: number, data: {
  actionId: string
  warehouseCode: string
  businessDate: string
  lines: MaterialLineInput[]
}) {
  return request.post<ApiResponse<WorkOrderView>>(
    `/manufacturing/work-orders/${id}/issues`, data)
}

export function confirmOperation(id: number, operationId: number, data: {
  actionId: string
  confirmedQty: string
  confirmedMinutes: string
  businessDate?: string
}) {
  return request.post<ApiResponse<OperationView>>(
    `/manufacturing/work-orders/${id}/operations/${operationId}/confirm`, data)
}

export function recordQc(id: number, data: {
  actionId: string
  inspectedQty: string
  passedQty: string
  failedQty: string
  failDisposition: string
  batchNo: string
  inspector?: string
  remark?: string
}) {
  return request.post<ApiResponse<QcResultView>>(
    `/manufacturing/work-orders/${id}/qc-results`, {
      actionId: data.actionId,
      inspectedQty: data.inspectedQty,
      passedQty: data.passedQty,
      failedQty: data.failedQty,
      disposition: data.failDisposition,
      batchNo: data.batchNo,
      inspector: data.inspector,
      remark: data.remark,
    })
}

export function completeWorkOrder(id: number, data: {
  actionId: string
  qcResultId: number
  unitCost?: string
  warehouseCode: string
  businessDate: string
  fgBatchNo?: string
}) {
  return request.post<ApiResponse<CompletionView>>(
    `/manufacturing/work-orders/${id}/completions`, data)
}

export function getCostTrace(id: number) {
  return request.get<ApiResponse<CostTraceView>>(`/manufacturing/work-orders/${id}/costs`)
}

export function retryOperationCost(id: number, collectionId: number) {
  return request.post<ApiResponse<CostCollectionView>>(
    `/manufacturing/work-orders/${id}/operation-costs/${collectionId}/retry`)
}

export function retryCostAllocation(id: number, allocationId: number) {
  return request.post<ApiResponse<CostTraceView['allocations'][number]>>(
    `/manufacturing/work-orders/${id}/cost-allocations/${allocationId}/retry`)
}

export function getGenealogy(id: number) {
  return request.get<ApiResponse<GenealogyView[]>>(
    `/manufacturing/work-orders/${id}/genealogy`)
}

export function listRates(workCenterId?: number) {
  return request.get<ApiResponse<RateView[]>>('/manufacturing/work-center-rates', {
    params: { workCenterId },
  })
}

export function saveRate(data: {
  workCenterId: number
  ratePerHour: string
  effectiveFrom: string
  approvedBy: string
  approvalRef?: string
}) {
  return request.post<ApiResponse<RateView>>('/manufacturing/work-center-rates', data)
}
