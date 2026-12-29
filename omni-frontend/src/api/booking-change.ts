/**
 * @module api/booking-change
 * 订舱变更审批申请与工作流重试启动 API 客户端。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'

export interface ChangeDetailVO {
  id: number
  segmentId?: number | null
  fieldName: string
  oldValue?: string | null
  newValue?: string | null
}

export interface ChangeRequestVO {
  id: number
  changeNo: string
  resId: number
  segmentId?: number | null
  ownParticipantCode?: string | null
  changeType: string
  changeSource: string
  changeReason?: string | null
  changeReply?: string | null
  status: string
  approvalAttempt: number
  workflowStartStatus?: string | null
  processInstanceId?: string | null
  executeSuccess?: number | null
  executeRemark?: string | null
  createTime?: string | null
  details: ChangeDetailVO[]
}

export interface SubmitChangePayload {
  resId: number
  segmentIds?: number[]
  changeType: 'FLIGHT_UU' | 'FLIGHT_EDIT' | 'FLIGHT_TRANSFER' | 'SALES_POLICY'
  changeReason?: string
  newPieces?: number
  newWeight?: string
  newChargeWeight?: string
  newVolume?: string
  newRemarks?: string
  newSphcd?: string
  newSegRemarks?: string
  targetCarrierCode?: string
  targetFlightNo?: string
  targetFlightDate?: string
  targetDepAirportCode?: string
  targetArrAirportCode?: string
  newSalesPolicyCode?: string
}

export function pageBookingChanges(params: { pageNum?: number; pageSize?: number; resId?: number; status?: string }) {
  return request.get<ApiResponse<PageResult<ChangeRequestVO>>>('/booking/changes', { params })
}

export function submitBookingChange(data: SubmitChangePayload) {
  return request.post<ApiResponse<{
    directAgreedChange?: ChangeRequestVO | null
    approvalChange?: ChangeRequestVO | null
    message: string
  }>>('/booking/changes/submit', data)
}

export function retryStartChangeWorkflow(changeId: number) {
  return request.post<ApiResponse<ChangeRequestVO>>(`/booking/changes/${changeId}/retry-start`)
}
