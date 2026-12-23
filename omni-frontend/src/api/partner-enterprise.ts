/**
 * @module api/partner-enterprise
 * 客商企业化档案、工商核验预判重、绑定/地址/开票/银行/资质/外码、群组、治理策略与变更审批 API。
 */
import request from './request'
import type { ApiResponse, PageResult } from '@/types/api'
import type { MasterPartner } from './master'

/** 实体主键类型（兼容 64 位雪花 ID 字符串与数值）。 */
export type EntityId = string | number

/** 工商核验与联想返回的企业画像。 */
export interface EnterpriseProfile {
  name: string
  creditCode?: string
  legalRepresentative?: string
  enterpriseStatus?: string
  registeredAddress?: string
  domicileType?: string
  verifiedAt?: string
}

/** 建档前预判重请求参数。 */
export interface PartnerPreflightRequest {
  name?: string
  creditCode?: string
  shortName?: string
}

/** 预判重单条命中记录。 */
export interface PartnerPreflightHit {
  hitType: string
  partnerId: EntityId
  partnerCode?: string
  maskedName?: string
  maskedCreditCode?: string
  conflictLevel: string
  reason?: string
  sourceMappings?: string[]
}

/** 建档前预判重响应结果。 */
export interface PartnerPreflightResult {
  conflictLevel: string
  allowSubmit: boolean
  hits: PartnerPreflightHit[]
  suggestions: EnterpriseProfile[]
  verifiedProfile?: EnterpriseProfile | null
}

/** 客商×我方法人×角色核算绑定视图。 */
export interface PartnerBinding {
  id: EntityId
  partnerId: EntityId
  legalEntityId: EntityId
  legalEntityCode: string
  roleCode: string
  cooperationStatus: string
  settlementMode?: string
  paymentTermCode?: string | null
  defaultCurrency?: string | null
  creditPoolMode?: string | null
  financeAccountCode?: string | null
  version: number
}

/** 客商地址视图。 */
export interface PartnerAddress {
  id: EntityId
  addressType: string
  countryCode?: string
  province?: string
  city?: string
  district?: string
  detailAddress: string
  postalCode?: string
  defaultFlag?: number
  status?: number
  version: number
}

/** 客商税务开票档案视图。 */
export interface PartnerTaxProfile {
  id: EntityId
  taxNo?: string
  invoiceTitle: string
  taxpayerType?: string
  registeredAddress?: string
  registeredPhone?: string
  bankName?: string
  bankAccountNo?: string
  invoiceEmail?: string
  defaultFlag?: number
  status?: number
  version: number
}

/** 客商银行账户视图。 */
export interface PartnerBankAccount {
  id: EntityId
  accountUsage?: string
  currencyCode?: string
  accountName: string
  accountNo: string
  bankName: string
  bankBranch?: string
  primaryFlag?: number
  status?: number
  version: number
}

/** 客商资质证照视图。 */
export interface PartnerQualification {
  id: EntityId
  qualificationType: string
  qualificationName: string
  qualificationNo?: string
  issuingAuthority?: string
  issueDate?: string
  expiryDate?: string
  status?: number
  version: number
}

/** 客商外部系统编码视图。 */
export interface PartnerExtCode {
  id: EntityId
  legalEntityId?: EntityId
  extSystem: string
  extCode: string
  status?: number
  version: number
}

/** 客商群组视图。 */
export interface PartnerGroup {
  id: EntityId
  groupCode?: string
  groupName: string
  groupType?: string
  parentPartnerId?: EntityId | null
  status?: number
  version: number
  members?: PartnerGroupMember[]
}

/** 客商群组成员视图。 */
export interface PartnerGroupMember {
  partnerId: EntityId
  partnerCode?: string
  partnerName?: string
  groupType?: string
  joinedAt?: string
}

/** 客商治理策略视图。 */
export interface PartnerPolicy {
  id: EntityId
  businessSegment?: string
  roleCode?: string
  partnerCategory?: string
  approvalMode?: string
  workflowCategory?: string
  requiredBeforeSubmit?: string[]
  reapprovalTriggerFields?: string[]
  exemptInternalPartner?: number
  creditControlEnabled?: number
  status?: number
  version: number
}

/** 客商变更审批单视图。 */
export interface PartnerChangeRequest {
  id: EntityId
  partnerId: EntityId
  requestNo: string
  changeType: string
  status: string
  diffJson?: string
  financeSupplementJson?: string
  submittedBy?: string
  submittedTime?: string
  completedTime?: string
  reason?: string
  version?: number
}

/** 提交客商变更/准入请求。 */
export interface PartnerChangePayload {
  changeType: string
  roleCode?: string
  businessSegment?: string
  partnerCategory?: string
  partnerName?: string
  shortName?: string
  creditCode?: string
  taxNo?: string
  bankAccountNo?: string
  financeAccountCode?: string
  paymentTermCode?: string
  legalEntityCode?: string
  reason?: string
  clientRequestId?: string
}

/** 企业工商信息联想。 */
export function enterpriseSuggest(keyword: string) {
  return request.get<ApiResponse<EnterpriseProfile[]>>('/master/partners/enterprise-suggest', {
    params: { keyword },
  })
}

/** 按信用代码核验企业工商信息。 */
export function verifyEnterprise(creditCode: string) {
  return request.get<ApiResponse<EnterpriseProfile | null>>('/master/partners/verify', {
    params: { creditCode },
  })
}

/** 建档前跨库预判重。 */
export function partnerPreflightDuplicate(payload: PartnerPreflightRequest) {
  return request.post<ApiResponse<PartnerPreflightResult>>('/master/partners/preflight-duplicate', payload)
}

/** 查询单个客商主数据。 */
export function getPartnerProfile(partnerId: EntityId) {
  return request.get<ApiResponse<MasterPartner>>(`/master/partners/${partnerId}`)
}

/** 查询客商绑定法人列表。 */
export function listPartnerBindings(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerBinding[]>>(`/master/partners/${partnerId}/legal-entities`)
}

/** 绑定客商我方法人。 */
export function bindPartnerLegalEntity(
  partnerId: EntityId,
  payload: {
    legalEntityCode: string
    roleCode: string
    settlementMode?: string
    paymentTermCode?: string
    defaultCurrency?: string
    creditPoolMode?: string
  },
) {
  return request.post<ApiResponse<PartnerBinding>>(`/master/partners/${partnerId}/legal-entities`, payload)
}

/** 查询客商地址列表。 */
export function listPartnerAddresses(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerAddress[]>>(`/master/partners/${partnerId}/addresses`)
}

/** 新增客商地址。 */
export function createPartnerAddress(
  partnerId: EntityId,
  payload: { addressType: string; detailAddress: string; countryCode?: string; defaultFlag?: number },
) {
  return request.post<ApiResponse<PartnerAddress>>(`/master/partners/${partnerId}/addresses`, payload)
}

/** 设为默认客商地址。 */
export function setDefaultPartnerAddress(partnerId: EntityId, id: EntityId) {
  return request.post<ApiResponse<PartnerAddress>>(`/master/partners/${partnerId}/addresses/${id}/default`)
}

/** 查询客商开票档案列表。 */
export function listPartnerTaxProfiles(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerTaxProfile[]>>(`/master/partners/${partnerId}/tax-profiles`)
}

/** 新增客商税务开票档案。 */
export function createPartnerTaxProfile(
  partnerId: EntityId,
  payload: { taxNo?: string; invoiceTitle: string; taxpayerType?: string; defaultFlag?: number },
) {
  return request.post<ApiResponse<PartnerTaxProfile>>(`/master/partners/${partnerId}/tax-profiles`, payload)
}

/** 设为默认客商税务档案。 */
export function setDefaultPartnerTaxProfile(partnerId: EntityId, id: EntityId) {
  return request.post<ApiResponse<PartnerTaxProfile>>(`/master/partners/${partnerId}/tax-profiles/${id}/default`)
}

/** 查询客商银行账户列表。 */
export function listPartnerBankAccounts(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerBankAccount[]>>(`/master/partners/${partnerId}/bank-accounts`)
}

/** 新增客商银行账户。 */
export function createPartnerBankAccount(
  partnerId: EntityId,
  payload: {
    accountUsage?: string
    currencyCode?: string
    accountName: string
    accountNo: string
    bankName: string
    primaryFlag?: number
  },
) {
  return request.post<ApiResponse<PartnerBankAccount>>(`/master/partners/${partnerId}/bank-accounts`, payload)
}

/** 设为默认客商银行账户。 */
export function setDefaultPartnerBankAccount(partnerId: EntityId, id: EntityId) {
  return request.post<ApiResponse<PartnerBankAccount>>(`/master/partners/${partnerId}/bank-accounts/${id}/default`)
}

/** 查询客商资质列表。 */
export function listPartnerQualifications(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerQualification[]>>(`/master/partners/${partnerId}/qualifications`)
}

/** 新增客商资质证照。 */
export function createPartnerQualification(
  partnerId: EntityId,
  payload: { qualificationType: string; qualificationName: string; qualificationNo?: string; expiryDate?: string },
) {
  return request.post<ApiResponse<PartnerQualification>>(`/master/partners/${partnerId}/qualifications`, payload)
}

/** 查询客商外部编码列表。 */
export function listPartnerExtCodes(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerExtCode[]>>(`/master/partners/${partnerId}/ext-codes`)
}

/** 新增客商外部系统编码。 */
export function createPartnerExtCode(
  partnerId: EntityId,
  payload: { extSystem: string; extCode: string; legalEntityId?: EntityId },
) {
  return request.post<ApiResponse<PartnerExtCode>>(`/master/partners/${partnerId}/ext-codes`, payload)
}

/** 查询客商群组分页。 */
export function listPartnerGroups(params: {
  page: number
  size: number
  keyword?: string
  groupType?: string
  status?: number
}) {
  return request.get<ApiResponse<PageResult<PartnerGroup>>>('/master/partner-groups/list', { params })
}

/** 查询单个客商归属群组列表。 */
export function listPartnerGroupsByPartner(partnerId: EntityId) {
  return request.get<ApiResponse<PartnerGroup[]>>(`/master/partner-groups/by-partner/${partnerId}`)
}

/** 新建客商群组。 */
export function createPartnerGroup(payload: {
  groupCode?: string
  groupName: string
  groupType?: string
  parentPartnerId?: EntityId
  status?: number
}) {
  return request.post<ApiResponse<PartnerGroup>>('/master/partner-groups', payload)
}

/** 新增群组成员。 */
export function addPartnerGroupMember(groupId: EntityId, partnerId: EntityId) {
  return request.post<ApiResponse<PartnerGroup>>(`/master/partner-groups/${groupId}/members`, {
    partnerId,
  })
}

/** 移除群组成员。 */
export function removePartnerGroupMember(groupId: EntityId, partnerId: EntityId) {
  return request.delete<ApiResponse<PartnerGroup>>(
    `/master/partner-groups/${groupId}/members/${partnerId}`,
  )
}

/** 查询治理策略列表。 */
export function listPartnerPolicies() {
  return request.get<ApiResponse<PartnerPolicy[]>>('/master/partner-policies/list')
}

/** 新建治理策略。 */
export function createPartnerPolicy(payload: Partial<PartnerPolicy>) {
  return request.post<ApiResponse<PartnerPolicy>>('/master/partner-policies', payload)
}

/** 更新治理策略。 */
export function updatePartnerPolicy(id: EntityId, payload: Partial<PartnerPolicy>) {
  return request.put<ApiResponse<PartnerPolicy>>(`/master/partner-policies/${id}`, payload)
}

/** 查询变更审批单列表。 */
export function listPartnerChanges(partnerId?: EntityId) {
  return request.get<ApiResponse<PartnerChangeRequest[]>>('/master/partner-changes/list', {
    params: partnerId ? { partnerId } : undefined,
  })
}

/** 提交客商变更。 */
export function submitPartnerChange(partnerId: EntityId, payload: PartnerChangePayload) {
  return request.post<ApiResponse<{ action: string; changedFields?: string[] }>>(
    `/master/partner-changes/partners/${partnerId}`,
    payload,
  )
}

/** 撤销审批中的客商变更单。 */
export function cancelPartnerChange(changeId: EntityId, reason?: string) {
  return request.post<ApiResponse<PartnerChangeRequest>>(
    `/master/partner-changes/${changeId}/cancel`,
    { reason },
  )
}

/** 财务审补录。 */
export function financeSupplementChange(
  changeId: EntityId,
  payload: {
    legalEntityCode?: string
    roleCode?: string
    financeAccountCode?: string
    paymentTermCode?: string
    partnerCategory?: string
  },
) {
  return request.put<ApiResponse<PartnerChangeRequest>>(
    `/master/partner-changes/${changeId}/finance-supplement`,
    payload,
  )
}

/** 拉黑客商。 */
export function blacklistPartner(partnerId: EntityId, payload: { version: number; reason: string }) {
  return request.post<ApiResponse<Record<string, unknown>>>(
    `/master/partners/${partnerId}/blacklist`,
    payload,
  )
}

/** 解禁客商。 */
export function restorePartnerBlacklist(partnerId: EntityId, version: number) {
  return request.post<ApiResponse<Record<string, unknown>>>(
    `/master/partners/${partnerId}/restore-blacklist`,
    { version },
  )
}
