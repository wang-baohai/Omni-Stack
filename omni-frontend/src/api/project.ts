/**
 * @module api/project
 * 项目、任务、工时与盈利 API。
 */
import request from './request'
import type { ApiResponse } from '@/types/api'

export interface ProjectView {
  id: string | number
  projectCode: string
  projectName: string
  legalEntityCode: string
  ownerUserId: number
  ownerUnitId: number | null
  startDate: string
  endDate: string | null
  status: string
  currencyCode: string
}

export interface TaskView {
  id: string | number
  projectId: string | number
  taskCode: string
  taskName: string
  assigneeUserId: number | null
  plannedHours: string
  status: string
}

export interface TimesheetView {
  id: string | number
  projectId: string | number
  taskId: string | number
  userId: number
  workDate: string
  hours: string
  status: string
  ratePerHour: string | null
  amount: string | null
  confirmActionId: string | null
  returnedReason: string | null
}

export function listProjects() {
  return request.get<ApiResponse<ProjectView[]>>('/project/projects')
}

export function createProject(data: {
  projectCode: string
  projectName: string
  legalEntityCode: string
  ownerUserId?: number
  startDate: string
  endDate?: string
  requestId: string
}) {
  return request.post<ApiResponse<ProjectView>>('/project/projects', data)
}

export function listTasks(projectId: string | number) {
  return request.get<ApiResponse<TaskView[]>>(`/project/projects/${projectId}/tasks`)
}

export function createTask(projectId: string | number, data: {
  taskCode: string
  taskName: string
  plannedHours: string
}) {
  return request.post<ApiResponse<TaskView>>(
    `/project/projects/${projectId}/tasks`, data)
}

export function listTimesheets(projectId: string | number) {
  return request.get<ApiResponse<TimesheetView[]>>('/project/timesheets', {
    params: { projectId },
  })
}

export function createTimesheet(data: {
  actionId: string
  projectId: string | number
  taskId: string | number
  workDate: string
  hours: string
  description?: string
}) {
  return request.post<ApiResponse<TimesheetView>>('/project/timesheets', data)
}

export function confirmTimesheet(id: string | number, actionId: string, ratePerHour: string) {
  return request.post<ApiResponse<TimesheetView>>(
    `/project/timesheets/${id}/confirm`, { actionId, ratePerHour })
}

export function returnTimesheet(id: string | number, actionId: string, reason: string) {
  return request.post<ApiResponse<TimesheetView>>(
    `/project/timesheets/${id}/return`, { actionId, reason })
}

