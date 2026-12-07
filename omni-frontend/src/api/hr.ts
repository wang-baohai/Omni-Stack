/**
 * @module api/hr
 * HR 员工、考勤、休假与工资批次 API。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'

type HrId = string | number

export interface EmployeeView {
  id: HrId
  employeeNo: string
  employeeName: string
  gender: string | null
  status: string
  legalEntityCode: string
  departmentId: HrId | null
  positionName: string | null
  managerUserId: HrId | null
  hireDate: string
  leaveDate: string | null
  userId: HrId | null
  idNumber: string | null
  phone: string | null
  email: string | null
  bankAccount: string | null
  baseSalary: string | null
}

export interface AttendanceView {
  id: HrId
  employeeId: HrId
  workDate: string
  clockIn: string | null
  clockOut: string | null
  hours: string
  status: string
}

export interface BalanceView {
  id: HrId
  employeeId: HrId
  leaveType: string
  balanceYear: number
  totalDays: string
  usedDays: string
  remainingDays: string
}

export interface LeaveView {
  id: HrId
  employeeId: HrId
  leaveType: string
  startDate: string
  endDate: string
  days: string
  status: string
  approvalRef: string | null
  approvalModelVersionId?: HrId | null
  approvalStartErrorCode?: number | null
  approvalRetryable?: boolean
  reason: string | null
}

export interface PayrollBatchView {
  id: string | number
  batchKey: string
  period: string
  currencyCode: string
  totalAmount: string
  approvedNetAmount: string | null
  inputBatchKey?: string | null
  inputSourceSha256?: string | null
  lineCount: number
  contentSha256: string
  status: string
  approvalRef: string
  handoffActionId: string | null
  voucherId: string | number | null
  failureMessage: string | null
}

export interface PayrollHandoffView {
  id: string | number
  batchId: string | number
  handoffActionId: string
  totalAmount: string
  status: string
  voucherId: string | number | null
  failureMessage: string | null
}

export interface PayrollPaymentStatus {
  batchKey: string
  status: string
  approvedNetAmount: string | null
  accrualVoucherId: string | null
  paymentVoucherId: string | null
}

export interface PayrollEmployeeInput {
  employeeNo: string
  workedHours: string
  attendanceByStatus: Record<string, number>
  approvedLeaveDays: Record<string, string>
}

export interface PayrollInputSummary {
  schemaVersion: number
  legalEntityCode: string
  period: string
  attendanceCount: number
  approvedLeaveCount: number
  workedHours: string
  employees: PayrollEmployeeInput[]
  sourceSha256: string
}

export interface PayrollInputBatch {
  id: string
  batchKey: string
  approvalRef: string
  reviewedBy: string
  summary: PayrollInputSummary
}

type PayrollInputScope = Pick<PayrollInputSummary, 'legalEntityCode' | 'period'>

export function previewPayrollInput(params: PayrollInputScope) {
  return request.get<ApiResponse<PayrollInputSummary>>('/hr/payroll-inputs/preview', { params })
}

export function listPayrollInputs(params: PayrollInputScope) {
  return request.get<ApiResponse<PayrollInputBatch[]>>('/hr/payroll-inputs', { params })
}

export function freezePayrollInput(data: PayrollInputScope & { batchKey: string; sourceSha256: string; approvalRef: string }) {
  return request.post<ApiResponse<PayrollInputBatch>>('/hr/payroll-inputs', data)
}

export function listEmployees() {
  return request.get<ApiResponse<EmployeeView[]>>('/hr/employees')
}

export function createEmployee(data: {
  employeeNo: string
  employeeName: string
  legalEntityCode: string
  hireDate: string
  leaveDate?: string
  positionName?: string
  departmentId?: HrId
  managerUserId?: HrId
  idNumber?: string
  phone?: string
  email?: string
  bankAccount?: string
  baseSalary?: string
  userId?: HrId
}) {
  return request.post<ApiResponse<EmployeeView>>('/hr/employees', data)
}

export function listAttendance(employeeId: HrId, from?: string, to?: string) {
  return request.get<ApiResponse<AttendanceView[]>>('/hr/attendance', {
    params: { employeeId, from, to },
  })
}

export function recordAttendance(data: {
  employeeId?: HrId
  workDate: string
  clockIn?: string
  clockOut?: string
  hours: string
  status?: string
}) {
  return request.post<ApiResponse<AttendanceView>>('/hr/attendance', data)
}

export function listBalances(employeeId: HrId, year: number) {
  return request.get<ApiResponse<BalanceView[]>>('/hr/leave-balances', {
    params: { employeeId, year },
  })
}

export function initializeBalance(data: {
  employeeId: HrId
  leaveType: string
  balanceYear: number
  totalDays: string
}) {
  return request.post<ApiResponse<BalanceView>>('/hr/leave-balances', data)
}

export function listLeaves(employeeId: HrId) {
  return request.get<ApiResponse<LeaveView[]>>('/hr/leaves', {
    params: { employeeId },
  })
}

export function submitLeave(data: {
  actionId: string
  employeeId?: HrId
  leaveType: string
  startDate: string
  endDate: string
  reason?: string
}) {
  return request.post<ApiResponse<LeaveView>>('/hr/leaves', data)
}

export function retryLeaveApproval(id: HrId) {
  return request.post<ApiResponse<LeaveView>>(`/hr/leaves/${id}/retry-approval`)
}

export function listPayrollBatches() {
  return request.get<ApiResponse<PayrollBatchView[]>>('/hr/payroll-batches')
}

export function importPayroll(data: {
  batchKey: string
  legalEntityCode: string
  period: string
  currencyCode?: string
  approvalRef: string
  approvedNetAmount?: string
  inputBatchKey?: string
  inputSourceSha256?: string
  lines: { employeeNo: string; amount: string }[]
}) {
  return request.post<ApiResponse<PayrollBatchView>>('/hr/payroll-batches', data)
}

export function approvePayroll(id: PayrollBatchView['id']) {
  return request.post<ApiResponse<PayrollBatchView>>(
    `/hr/payroll-batches/${id}/approve`)
}

export function handoffPayroll(id: PayrollBatchView['id'], actionId: string) {
  return request.post<ApiResponse<PayrollHandoffView>>(
    `/hr/payroll-batches/${id}/handoff`, { actionId })
}

export function getPayrollPaymentStatus(id: PayrollBatchView['id']) {
  return request.get<ApiResponse<PayrollPaymentStatus>>(`/hr/payroll-batches/${id}/payment-status`)
}
