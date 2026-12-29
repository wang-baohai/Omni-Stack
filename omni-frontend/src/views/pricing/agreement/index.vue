<script setup lang="ts">
/** 运价模板与协议全生命周期工作台：二级模板树、3 步协议向导、策略化矩阵编辑、重叠检测、精确绿红 Diff、审批发布与删除治理。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  checkAgreementOverlaps,
  copyAgreement,
  createAgreement,
  createTemplateL1,
  createTemplateL2,
  deleteAgreementDraft,
  deleteTemplateL1,
  deleteTemplateL2,
  diffAgreements,
  getAgreementDetail,
  listAgreementDeleteRequests,
  listPublishedRows,
  listTemplateTree,
  pageAgreements,
  submitAgreementDeleteRequest,
  submitAgreementForApproval,
  updateAgreement,
  type AgreementDeleteVO,
  type AgreementDiffResultVO,
  type AgreementItemInput,
  type AgreementSavePayload,
  type AgreementVO,
  type OverlapCheckResultVO,
  type RatePublishedVO,
  type TemplateL1SavePayload,
  type TemplateL2SavePayload,
  type TemplateL2VO,
  type TemplateTreeVO,
} from '@/api/pricing-agreement'
import { pagePricingGroups, type GroupDetailVO } from '@/api/pricing-master-data'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'
import { applyAllInToggle, presetForPricingMeth, resolveMatrixEditor } from '@/utils/agreement-matrix'
import WeightLevelGrid from './components/WeightLevelGrid.vue'
import DensityMatrixGrid from './components/DensityMatrixGrid.vue'
import UldPivotTable from './components/UldPivotTable.vue'
import ZbljTierTable from './components/ZbljTierTable.vue'
import AgreementDiffDrawer from './components/AgreementDiffDrawer.vue'
import PricingExcelImportDialog from '@/components/cargo/PricingExcelImportDialog.vue'

const { t } = useI18n()
const activeTab = ref('agreements')
const loading = ref(false)
const saving = ref(false)
const importDialogVisible = ref(false)

const pricingMethOptions = [
  { code: 'WEIGHTLEVEL', label: 'WEIGHTLEVEL' },
  { code: 'MDBL', label: 'MDBL' },
  { code: 'DBSY', label: 'DBSY' },
  { code: 'ZBLJ', label: 'ZBLJ' },
  { code: 'DBLJ', label: 'DBLJ' },
  { code: 'DXLD', label: 'DXLD' },
  { code: 'THLD', label: 'THLD' },
  { code: 'BJMS', label: 'BJMS' },
  { code: 'BCMS', label: 'BCMS' },
  { code: 'KCBC', label: 'KCBC' },
]
const allExtraCodes = ['MY', 'MS', 'AW', 'CG', 'SC']

// ==================== 1. 协议列表 ====================
const agreements = ref<AgreementVO[]>([])
const agreementTotal = ref(0)
const query = reactive({
  pageNum: 1,
  pageSize: 20,
  pricingMeth: '',
  status: '',
  keyword: '',
})
const deleteRequests = ref<AgreementDeleteVO[]>([])
const groupOptions = ref<GroupDetailVO[]>([])

// ==================== 2. 模板树 ====================
const templateTree = ref<TemplateTreeVO[]>([])
const l1DialogVisible = ref(false)
const l1Form = reactive<TemplateL1SavePayload>({
  templateCode: '',
  templateName: '',
  businessLine: 'CARGO',
  di: 'I',
  status: 'ACTIVE',
  remark: '',
})
const l2DialogVisible = ref(false)
const l2Form = reactive<TemplateL2SavePayload>({
  l1Id: 0,
  templateCode: '',
  templateName: '',
  pricingMeth: 'WEIGHTLEVEL',
  packageType: 'BULK',
  pmFlag: 0,
  optimalFlag: 0,
  bookingFlag: 1,
  weightLevelCode: 'INTL_STD',
  densityLevelCode: '',
  defaultSalesPolicyCode: 'CONTRACT',
  status: 'ACTIVE',
  remark: '',
})

// ==================== 3. 3 步协议向导 ====================
const wizardVisible = ref(false)
const wizardStep = ref(0)
const editingAgreementId = ref<number | null>(null)
const wizardReadonly = ref(false)
const wizardForm = reactive<AgreementSavePayload>({
  agreementNo: '',
  agreementName: '',
  templateL2Id: null,
  pricingMeth: 'WEIGHTLEVEL',
  salesPolicyCode: 'CONTRACT',
  di: 'I',
  agentSixCode: 'AGT001',
  agentGroupId: null,
  vipCode: '',
  productCode: 'GEN',
  currencyCode: 'CNY',
  areaCode: 'CN',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: new Date(Date.now() + 90 * 86400000).toISOString().slice(0, 10),
  parentAgreementId: null,
  remark: '',
  items: [],
  dateRanges: [],
  basePrices: [],
})

const flatL2Templates = computed<TemplateL2VO[]>(() =>
  templateTree.value.flatMap((l1) => l1.children || []),
)

function createDefaultItem(meth: string): AgreementItemInput {
  return {
    origin: 'PVG',
    dest: 'LAX',
    originGroupId: null,
    destGroupId: null,
    transAirports: '',
    flightNo: '',
    cargoCode: '',
    splCode: '',
    cargoGroupId: null,
    uldType: meth === 'DBSY' || meth === 'ZBLJ' ? 'PMC' : '',
    isAllIn: 0,
    extraFlag: 1,
    allowedExtraCodes: 'MY,MS,AW',
    optimalFlag: 0,
    pmFlag: 0,
    minCharge: '320.00',
    sortOrder: 1,
    prices: presetForPricingMeth(meth),
  }
}

// ==================== 4. 重叠检测 / Diff / 发布行 / 删除审批弹窗 ====================
const overlapDialogVisible = ref(false)
const overlapTargetId = ref<number | null>(null)
const overlapResult = ref<OverlapCheckResultVO | null>(null)

const diffDrawerVisible = ref(false)
const diffLoading = ref(false)
const diffResult = ref<AgreementDiffResultVO | null>(null)

const publishedDrawerVisible = ref(false)
const publishedRows = ref<RatePublishedVO[]>([])
const publishedAgreementNo = ref('')

const deleteDialogVisible = ref(false)
const deleteTarget = ref<AgreementVO | null>(null)
const deleteReason = ref('')

function statusTagType(status: string): 'info' | 'warning' | 'success' | 'danger' {
  if (status === 'PUBLISHED') return 'success'
  if (status === 'APPROVING') return 'warning'
  if (status === 'REJECTED' || status === 'DELETED') return 'danger'
  return 'info'
}

async function loadAgreements() {
  loading.value = true
  try {
    const res = await pageAgreements({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      pricingMeth: query.pricingMeth || undefined,
      status: query.status || undefined,
      keyword: query.keyword || undefined,
    })
    agreements.value = res.data.data.records
    agreementTotal.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

async function loadTemplates() {
  const res = await listTemplateTree()
  templateTree.value = res.data.data
}

async function loadDeleteRequests() {
  const res = await listAgreementDeleteRequests()
  deleteRequests.value = res.data.data
}

async function loadGroups() {
  const res = await pagePricingGroups({ pageNum: 1, pageSize: 100 })
  groupOptions.value = res.data.data.records
}

function handleTabChange(tab: string | number) {
  if (tab === 'agreements') void loadAgreements()
  else if (tab === 'templates') void loadTemplates()
  else if (tab === 'deleteRequests') void loadDeleteRequests()
}

function applyL2Template(l2Id: number | null) {
  if (!l2Id) return
  const tpl = flatL2Templates.value.find((item) => item.id === l2Id)
  if (!tpl) return
  wizardForm.pricingMeth = tpl.pricingMeth
  if (tpl.defaultSalesPolicyCode) {
    wizardForm.salesPolicyCode = tpl.defaultSalesPolicyCode
  }
  if (wizardForm.items.length === 0) {
    wizardForm.items = [createDefaultItem(tpl.pricingMeth)]
  }
}

function openCreateWizard(presetL2?: TemplateL2VO) {
  editingAgreementId.value = null
  wizardReadonly.value = false
  wizardStep.value = 0
  const meth = presetL2?.pricingMeth || 'WEIGHTLEVEL'
  Object.assign(wizardForm, {
    agreementNo: '',
    agreementName: presetL2 ? presetL2.templateName : '',
    templateL2Id: presetL2?.id ?? null,
    pricingMeth: meth,
    salesPolicyCode: presetL2?.defaultSalesPolicyCode || 'CONTRACT',
    di: 'I',
    agentSixCode: 'AGT001',
    agentGroupId: null,
    vipCode: '',
    productCode: 'GEN',
    currencyCode: 'CNY',
    areaCode: 'CN',
    effectiveDate: new Date().toISOString().slice(0, 10),
    expireDate: new Date(Date.now() + 90 * 86400000).toISOString().slice(0, 10),
    parentAgreementId: null,
    remark: '',
    items: [createDefaultItem(meth)],
    dateRanges: [],
    basePrices: [],
  })
  wizardVisible.value = true
}

async function openEditWizard(row: AgreementVO, readonly = false) {
  loading.value = true
  try {
    const res = await getAgreementDetail(row.id)
    const detail = res.data.data
    editingAgreementId.value = detail.id
    wizardReadonly.value = readonly || (detail.status !== 'DRAFT' && detail.status !== 'REJECTED')
    wizardStep.value = 0
    Object.assign(wizardForm, {
      agreementNo: detail.agreementNo,
      agreementName: detail.agreementName,
      templateL2Id: detail.templateL2Id ?? null,
      pricingMeth: detail.pricingMeth,
      salesPolicyCode: detail.salesPolicyCode,
      di: detail.di,
      agentSixCode: detail.agentSixCode ?? '',
      agentGroupId: detail.agentGroupId ?? null,
      vipCode: detail.vipCode ?? '',
      productCode: detail.productCode ?? '',
      currencyCode: detail.currencyCode,
      areaCode: detail.areaCode,
      effectiveDate: detail.effectiveDate,
      expireDate: detail.expireDate,
      parentAgreementId: detail.parentAgreementId ?? null,
      remark: detail.remark ?? '',
      items: detail.items.map((item) => ({
        origin: item.origin ?? '',
        dest: item.dest ?? '',
        originGroupId: item.originGroupId ?? null,
        destGroupId: item.destGroupId ?? null,
        transAirports: item.transAirports ?? '',
        flightNo: item.flightNo ?? '',
        cargoCode: item.cargoCode ?? '',
        splCode: item.splCode ?? '',
        cargoGroupId: item.cargoGroupId ?? null,
        uldType: item.uldType ?? '',
        isAllIn: item.isAllIn,
        extraFlag: item.extraFlag,
        allowedExtraCodes: item.allowedExtraCodes ?? '',
        optimalFlag: item.optimalFlag,
        pmFlag: item.pmFlag,
        minCharge: item.minCharge ?? null,
        sortOrder: item.sortOrder,
        prices: item.prices.map((p) => ({
          breakCode: p.breakCode,
          weightBreak: p.weightBreak ?? null,
          densityCode: p.densityCode ?? '',
          uldType: p.uldType ?? '',
          priceType: p.priceType,
          unitPrice: p.unitPrice,
          sortOrder: p.sortOrder,
        })),
      })),
      dateRanges: detail.dateRanges.map((d) => ({
        startDate: d.startDate,
        endDate: d.endDate,
        dayOfWeek: d.dayOfWeek,
      })),
      basePrices: detail.basePrices.map((b) => ({
        baseAgreementNo: b.baseAgreementNo,
        salesPolicyCodeList: b.salesPolicyCodeList,
        discountRate: b.discountRate,
        adjustAmount: b.adjustAmount,
      })),
    })
    wizardVisible.value = true
  } finally {
    loading.value = false
  }
}

function addItemRow() {
  wizardForm.items.push(createDefaultItem(wizardForm.pricingMeth))
}

function removeItemRow(index: number) {
  wizardForm.items.splice(index, 1)
}

function handleAllInToggle(item: AgreementItemInput, checked: boolean) {
  item.isAllIn = checked ? 1 : 0
  // IS_ALL_IN 开启后仅保留制单费 AW，与附加费开关独立解耦
  item.allowedExtraCodes = applyAllInToggle(item.allowedExtraCodes, checked)
}

function getAllowedExtraArray(item: AgreementItemInput): string[] {
  return (item.allowedExtraCodes || '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
}

function setAllowedExtraArray(item: AgreementItemInput, vals: string[]) {
  item.allowedExtraCodes = vals.join(',')
}

async function saveWizard() {
  saving.value = true
  try {
    const payload: AgreementSavePayload = {
      ...wizardForm,
      agreementNo: wizardForm.agreementNo || undefined,
      agentSixCode: wizardForm.agentSixCode || undefined,
      vipCode: wizardForm.vipCode || undefined,
      productCode: wizardForm.productCode || undefined,
    }
    if (editingAgreementId.value) {
      await updateAgreement(editingAgreementId.value, payload)
    } else {
      await createAgreement(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    wizardVisible.value = false
    await loadAgreements()
  } finally {
    saving.value = false
  }
}

async function handleCopy(row: AgreementVO) {
  loading.value = true
  try {
    const res = await copyAgreement(row.id)
    ElMessage.success(`${t('cargo.pricing.agmCopied')}: ${res.data.data.agreementNo}`)
    await loadAgreements()
  } finally {
    loading.value = false
  }
}

async function handleCheckAndSubmit(row: AgreementVO) {
  loading.value = true
  try {
    const res = await checkAgreementOverlaps(row.id)
    overlapTargetId.value = row.id
    overlapResult.value = res.data.data
    overlapDialogVisible.value = true
  } finally {
    loading.value = false
  }
}

async function confirmSubmitApproval() {
  if (!overlapTargetId.value) return
  saving.value = true
  try {
    await submitAgreementForApproval(overlapTargetId.value)
    ElMessage.success(t('cargo.pricing.agmSubmitSuccess'))
    overlapDialogVisible.value = false
    await loadAgreements()
  } finally {
    saving.value = false
  }
}

async function handleDiffWithParent(row: AgreementVO) {
  if (!row.parentAgreementId) {
    ElMessage.warning(t('cargo.pricing.agmNoParentForDiff'))
    return
  }
  diffDrawerVisible.value = true
  diffLoading.value = true
  try {
    const res = await diffAgreements(row.parentAgreementId, row.id)
    diffResult.value = res.data.data
  } finally {
    diffLoading.value = false
  }
}

async function handleDeleteDraft(row: AgreementVO) {
  await ElMessageBox.confirm(t('cargo.pricing.agmDeleteDraftConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteAgreementDraft(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAgreements()
}

function openDeleteApprovalDialog(row: AgreementVO) {
  deleteTarget.value = row
  deleteReason.value = ''
  deleteDialogVisible.value = true
}

async function confirmSubmitDeleteApproval() {
  if (!deleteTarget.value || !deleteReason.value.trim()) {
    ElMessage.warning(t('cargo.pricing.agmDeleteReasonRequired'))
    return
  }
  saving.value = true
  try {
    await submitAgreementDeleteRequest(deleteTarget.value.id, deleteReason.value.trim())
    ElMessage.success(t('cargo.pricing.agmDeleteRequestSubmitted'))
    deleteDialogVisible.value = false
    await loadDeleteRequests()
  } finally {
    saving.value = false
  }
}

async function inspectPublishedRows(row: AgreementVO) {
  publishedAgreementNo.value = row.agreementNo
  publishedDrawerVisible.value = true
  const res = await listPublishedRows(row.id)
  publishedRows.value = res.data.data
}

function openCreateL1() {
  Object.assign(l1Form, {
    templateCode: '',
    templateName: '',
    businessLine: 'CARGO',
    di: 'I',
    status: 'ACTIVE',
    remark: '',
  })
  l1DialogVisible.value = true
}

async function saveL1() {
  saving.value = true
  try {
    await createTemplateL1({ ...l1Form })
    ElMessage.success(t('cargo.common.saveSuccess'))
    l1DialogVisible.value = false
    await loadTemplates()
  } finally {
    saving.value = false
  }
}

async function removeL1(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.agmDeleteTemplateConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteTemplateL1(id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadTemplates()
}

function openCreateL2(l1Id: number) {
  Object.assign(l2Form, {
    l1Id,
    templateCode: '',
    templateName: '',
    pricingMeth: 'WEIGHTLEVEL',
    packageType: 'BULK',
    pmFlag: 0,
    optimalFlag: 0,
    bookingFlag: 1,
    weightLevelCode: 'INTL_STD',
    densityLevelCode: '',
    defaultSalesPolicyCode: 'CONTRACT',
    status: 'ACTIVE',
    remark: '',
  })
  l2DialogVisible.value = true
}

async function saveL2() {
  saving.value = true
  try {
    await createTemplateL2({ ...l2Form })
    ElMessage.success(t('cargo.common.saveSuccess'))
    l2DialogVisible.value = false
    await loadTemplates()
  } finally {
    saving.value = false
  }
}

async function removeL2(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.agmDeleteTemplateConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteTemplateL2(id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadTemplates()
}

onMounted(() => {
  void loadAgreements()
  void loadTemplates()
  void loadGroups()
})
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.agmPageTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.agmPageDesc') }}</p>
      </div>
      <div class="header-actions">
        <el-button
          v-permission="'pricing:import:execute'"
          type="success"
          plain
          @click="importDialogVisible = true"
        >
          {{ t('cargo.pricing.impOpenBtn') }}
        </el-button>
        <el-button
          v-permission="'pricing:agreement:write'"
          type="primary"
          @click="openCreateWizard()"
        >
          {{ t('cargo.pricing.agmNewWizard') }}
        </el-button>
        <el-button @click="handleTabChange(activeTab)">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-tabs v-model="activeTab" class="omni-bento-card cargo-tabs" @tab-change="handleTabChange">
      <!-- Tab 1: 运价协议列表 -->
      <el-tab-pane :label="t('cargo.pricing.agmTabList')" name="agreements">
        <div class="filter-bar">
          <el-select v-model="query.pricingMeth" clearable :placeholder="t('cargo.pricing.agmPricingMeth')" style="width: 190px">
            <el-option v-for="m in pricingMethOptions" :key="m.code" :label="m.label" :value="m.code" />
          </el-select>
          <el-select v-model="query.status" clearable :placeholder="t('cargo.common.status')" style="width: 150px">
            <el-option label="DRAFT" value="DRAFT" />
            <el-option label="APPROVING" value="APPROVING" />
            <el-option label="PUBLISHED" value="PUBLISHED" />
            <el-option label="REJECTED" value="REJECTED" />
            <el-option label="DELETED" value="DELETED" />
          </el-select>
          <el-input v-model="query.keyword" clearable :placeholder="t('cargo.pricing.agmKeywordPlaceholder')" style="width: 220px" />
          <el-button type="primary" @click="loadAgreements">{{ t('cargo.common.search') }}</el-button>
        </div>

        <el-table v-loading="loading" :data="agreements" border stripe>
          <el-table-column prop="agreementNo" :label="t('cargo.pricing.agmNo')" min-width="150" />
          <el-table-column prop="agreementName" :label="t('cargo.pricing.agmName')" min-width="180" />
          <el-table-column prop="pricingMeth" :label="t('cargo.pricing.agmPricingMeth')" width="125" />
          <el-table-column prop="salesPolicyCode" :label="t('cargo.common.salesPolicy')" width="110" />
          <el-table-column prop="di" label="D/I" width="60" align="center" />
          <el-table-column prop="currencyCode" :label="t('cargo.pricing.currencyCode')" width="75" align="center" />
          <el-table-column :label="t('cargo.pricing.agmEffectiveWindow')" min-width="185">
            <template #default="{ row }">{{ row.effectiveDate }} ~ {{ row.expireDate }}</template>
          </el-table-column>
          <el-table-column :label="t('cargo.common.status')" width="110" align="center">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="versionNo" label="V" width="55" align="center" />
          <el-table-column :label="t('cargo.common.actions')" width="330" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openEditWizard(row, row.status !== 'DRAFT' && row.status !== 'REJECTED')">
                {{ row.status === 'DRAFT' || row.status === 'REJECTED' ? t('cargo.common.edit') : t('cargo.pricing.agmDetailBtn') }}
              </el-button>
              <el-button v-permission="'pricing:agreement:write'" link type="primary" size="small" @click="handleCopy(row)">
                {{ t('cargo.pricing.agmCopy') }}
              </el-button>
              <el-button v-if="row.parentAgreementId" link type="warning" size="small" @click="handleDiffWithParent(row)">
                {{ t('cargo.pricing.agmDiffBtn') }}
              </el-button>
              <el-button
                v-if="row.status === 'DRAFT' || row.status === 'REJECTED'"
                v-permission="'pricing:agreement:approve'"
                link
                type="success"
                size="small"
                @click="handleCheckAndSubmit(row)"
              >
                {{ t('cargo.pricing.agmSubmitBtn') }}
              </el-button>
              <el-button
                v-if="row.status === 'PUBLISHED'"
                link
                type="info"
                size="small"
                @click="inspectPublishedRows(row)"
              >
                {{ t('cargo.pricing.agmPublishedRows') }}
              </el-button>
              <el-button
                v-if="row.status === 'DRAFT' || row.status === 'REJECTED'"
                v-permission="'pricing:agreement:write'"
                link
                type="danger"
                size="small"
                @click="handleDeleteDraft(row)"
              >
                {{ t('cargo.common.delete') }}
              </el-button>
              <el-button
                v-if="row.status === 'PUBLISHED'"
                v-permission="'pricing:agreement:approve'"
                link
                type="danger"
                size="small"
                @click="openDeleteApprovalDialog(row)"
              >
                {{ t('cargo.pricing.agmDeleteApprovalBtn') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-bar">
          <el-pagination
            v-model:current-page="query.pageNum"
            v-model:page-size="query.pageSize"
            layout="total, prev, pager, next"
            :total="agreementTotal"
            @current-change="loadAgreements"
          />
        </div>
      </el-tab-pane>

      <!-- Tab 2: 二级运价模板树 -->
      <el-tab-pane :label="t('cargo.pricing.agmTabTemplates')" name="templates">
        <div class="filter-bar">
          <el-button v-permission="'pricing:agreement:write'" type="primary" @click="openCreateL1">
            {{ t('cargo.pricing.agmAddTemplateL1') }}
          </el-button>
        </div>

        <div class="template-grid">
          <div v-for="l1 in templateTree" :key="l1.id" class="template-card">
            <div class="template-card__header">
              <div>
                <strong>{{ l1.templateName }}</strong>
                <el-tag size="small" style="margin-left: 8px">{{ l1.templateCode }}</el-tag>
                <el-tag size="small" type="info" style="margin-left: 6px">{{ l1.di }}</el-tag>
              </div>
              <div class="template-card__actions">
                <el-button v-permission="'pricing:agreement:write'" link type="primary" size="small" @click="openCreateL2(l1.id)">
                  {{ t('cargo.pricing.agmAddTemplateL2') }}
                </el-button>
                <el-button v-permission="'pricing:agreement:write'" link type="danger" size="small" @click="removeL1(l1.id)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </div>
            </div>
            <el-table :data="l1.children" border size="small">
              <el-table-column prop="templateCode" :label="t('cargo.pricing.agmTemplateCode')" min-width="140" />
              <el-table-column prop="templateName" :label="t('cargo.pricing.agmTemplateName')" min-width="160" />
              <el-table-column prop="pricingMeth" :label="t('cargo.pricing.agmPricingMeth')" width="130" />
              <el-table-column prop="packageType" :label="t('cargo.pricing.agmPackageType')" width="95" />
              <el-table-column prop="defaultSalesPolicyCode" :label="t('cargo.common.salesPolicy')" width="110" />
              <el-table-column :label="t('cargo.common.actions')" width="160">
                <template #default="{ row }">
                  <el-button v-permission="'pricing:agreement:write'" link type="primary" size="small" @click="openCreateWizard(row)">
                    {{ t('cargo.pricing.agmUseTemplate') }}
                  </el-button>
                  <el-button v-permission="'pricing:agreement:write'" link type="danger" size="small" @click="removeL2(row.id)">
                    {{ t('cargo.common.delete') }}
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </el-tab-pane>

      <!-- Tab 3: 删除审批记录 -->
      <el-tab-pane :label="t('cargo.pricing.agmTabDeleteRequests')" name="deleteRequests">
        <el-table :data="deleteRequests" border stripe>
          <el-table-column prop="deleteNo" :label="t('cargo.pricing.agmDeleteNo')" min-width="160" />
          <el-table-column prop="agreementNo" :label="t('cargo.pricing.agmNo')" min-width="150" />
          <el-table-column prop="reason" :label="t('cargo.pricing.agmDeleteReason')" min-width="220" />
          <el-table-column prop="status" :label="t('cargo.common.status')" width="120" />
          <el-table-column prop="processInstanceId" label="Process ID" min-width="180" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 3 步协议向导弹窗 -->
    <el-dialog
      v-model="wizardVisible"
      :title="editingAgreementId ? t('cargo.pricing.agmEditWizard') : t('cargo.pricing.agmNewWizard')"
      width="980px"
      destroy-on-close
    >
      <el-steps :active="wizardStep" finish-status="success" simple style="margin-bottom: 18px">
        <el-step :title="t('cargo.pricing.agmStep1Base')" />
        <el-step :title="t('cargo.pricing.agmStep2Matrix')" />
        <el-step :title="t('cargo.pricing.agmStep3RangeAndBase')" />
      </el-steps>

      <!-- Step 1: 模板与主档信息 -->
      <el-form v-show="wizardStep === 0" label-width="130px" :disabled="wizardReadonly">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item :label="t('cargo.pricing.agmSelectTemplate')">
              <el-select v-model="wizardForm.templateL2Id" clearable style="width: 100%" @change="applyL2Template">
                <el-option v-for="tpl in flatL2Templates" :key="tpl.id" :label="`${tpl.templateName} (${tpl.pricingMeth})`" :value="tpl.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.pricing.agmPricingMeth')">
              <el-select v-model="wizardForm.pricingMeth" style="width: 100%">
                <el-option v-for="m in pricingMethOptions" :key="m.code" :label="m.label" :value="m.code" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.pricing.agmName')">
              <el-input v-model="wizardForm.agreementName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.common.salesPolicy')">
              <el-input v-model="wizardForm.salesPolicyCode" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="D/I">
              <el-select v-model="wizardForm.di" style="width: 100%">
                <el-option :label="t('cargo.common.international')" value="I" />
                <el-option :label="t('cargo.common.domestic')" value="D" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item :label="t('cargo.pricing.currencyCode')">
              <el-input v-model="wizardForm.currencyCode" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item :label="t('cargo.pricing.areaCode')">
              <el-input v-model="wizardForm.areaCode" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.common.accAgentCode')">
              <el-input v-model="wizardForm.agentSixCode" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.pricing.agmAgentGroup')">
              <el-select v-model="wizardForm.agentGroupId" clearable style="width: 100%">
                <el-option
                  v-for="g in groupOptions.filter((x) => x.groupType === 'AGENT')"
                  :key="g.id"
                  :label="`${g.groupName} (${g.groupCode})`"
                  :value="g.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.common.startDate')">
              <el-date-picker
                v-model="wizardForm.effectiveDate"
                type="date"
                :value-format="CARGO_DATE_FORMAT"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="t('cargo.common.endDate')">
              <el-date-picker
                v-model="wizardForm.expireDate"
                type="date"
                :value-format="CARGO_DATE_FORMAT"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <!-- Step 2: 航线条件 + 策略化计价矩阵 -->
      <div v-show="wizardStep === 1" class="step-items">
        <div v-if="!wizardReadonly" class="matrix-header">
          <el-button type="primary" size="small" @click="addItemRow">{{ t('cargo.pricing.agmAddRouteItem') }}</el-button>
        </div>
        <div v-for="(item, idx) in wizardForm.items" :key="idx" class="route-card">
          <div class="route-card__top">
            <strong>#{{ idx + 1 }} {{ item.origin || '*' }} → {{ item.dest || '*' }}</strong>
            <el-button v-if="!wizardReadonly && wizardForm.items.length > 1" link type="danger" size="small" @click="removeItemRow(idx)">
              {{ t('cargo.common.delete') }}
            </el-button>
          </div>
          <el-row :gutter="10">
            <el-col :span="6">
              <el-input v-model="item.origin" :disabled="wizardReadonly" size="small" :placeholder="t('cargo.common.origin')" />
            </el-col>
            <el-col :span="6">
              <el-input v-model="item.dest" :disabled="wizardReadonly" size="small" :placeholder="t('cargo.common.dest')" />
            </el-col>
            <el-col :span="6">
              <el-select v-model="item.destGroupId" :disabled="wizardReadonly" clearable size="small" :placeholder="t('cargo.pricing.agmDestGroup')">
                <el-option
                  v-for="g in groupOptions.filter((x) => x.groupType === 'AIRPORT')"
                  :key="g.id"
                  :label="`${g.groupName} (${g.groupCode})`"
                  :value="g.id"
                />
              </el-select>
            </el-col>
            <el-col :span="6">
              <el-input v-model="item.splCode" :disabled="wizardReadonly" size="small" :placeholder="t('cargo.common.sphcd')" />
            </el-col>
          </el-row>

          <div class="allin-row">
            <el-checkbox
              :model-value="item.isAllIn === 1"
              :disabled="wizardReadonly"
              @update:model-value="(val: unknown) => handleAllInToggle(item, Boolean(val))"
            >
              IS_ALL_IN ({{ t('cargo.pricing.agmAllInHint') }})
            </el-checkbox>
            <el-checkbox
              :model-value="item.optimalFlag === 1"
              :disabled="wizardReadonly"
              @update:model-value="(val: unknown) => { item.optimalFlag = val ? 1 : 0 }"
            >
              {{ t('cargo.pricing.agmOptimalFlag') }}
            </el-checkbox>
            <el-select
              :model-value="getAllowedExtraArray(item)"
              :disabled="wizardReadonly || item.isAllIn === 1"
              multiple
              size="small"
              style="width: 240px"
              @update:model-value="(vals: unknown) => setAllowedExtraArray(item, vals as string[])"
            >
              <el-option v-for="ec in allExtraCodes" :key="ec" :label="ec" :value="ec" />
            </el-select>
          </div>

          <DensityMatrixGrid
            v-if="resolveMatrixEditor(wizardForm.pricingMeth) === 'DENSITY'"
            v-model="item.prices"
            :readonly="wizardReadonly"
          />
          <UldPivotTable
            v-else-if="resolveMatrixEditor(wizardForm.pricingMeth) === 'ULD_PIVOT'"
            v-model="item.prices"
            :readonly="wizardReadonly"
          />
          <ZbljTierTable
            v-else-if="resolveMatrixEditor(wizardForm.pricingMeth) === 'ZBLJ_TIER'"
            v-model="item.prices"
            :readonly="wizardReadonly"
          />
          <WeightLevelGrid
            v-else
            v-model="item.prices"
            :readonly="wizardReadonly"
          />
        </div>
      </div>

      <!-- Step 3: 多期有效期与基准价联动 -->
      <div v-show="wizardStep === 2" class="step-items">
        <div class="sub-block">
          <div class="sub-block__head">
            <strong>{{ t('cargo.pricing.agmBasePrices') }}</strong>
            <el-button
              v-if="!wizardReadonly"
              size="small"
              @click="wizardForm.basePrices.push({ baseAgreementNo: '', salesPolicyCodeList: 'PUBLIC,CONTRACT', discountRate: '0.9200', adjustAmount: '0.00' })"
            >
              {{ t('cargo.common.create') }}
            </el-button>
          </div>
          <el-table :data="wizardForm.basePrices" border size="small">
            <el-table-column :label="t('cargo.pricing.agmBaseNo')" min-width="150">
              <template #default="{ row }">
                <el-input v-model="row.baseAgreementNo" :disabled="wizardReadonly" size="small" />
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.agmPolicyList')" min-width="180">
              <template #default="{ row }">
                <el-input v-model="row.salesPolicyCodeList" :disabled="wizardReadonly" size="small" placeholder="PUBLIC,CONTRACT" />
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.agmDiscountRate')" width="120">
              <template #default="{ row }">
                <el-input v-model="row.discountRate" :disabled="wizardReadonly" size="small" />
              </template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.agmAdjustAmount')" width="120">
              <template #default="{ row }">
                <el-input v-model="row.adjustAmount" :disabled="wizardReadonly" size="small" />
              </template>
            </el-table-column>
            <el-table-column v-if="!wizardReadonly" width="76">
              <template #default="{ $index }">
                <el-button link type="danger" size="small" @click="wizardForm.basePrices.splice($index, 1)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </div>

      <template #footer>
        <el-button v-if="wizardStep > 0" @click="wizardStep -= 1">{{ t('cargo.pricing.agmPrevStep') }}</el-button>
        <el-button v-if="wizardStep < 2" type="primary" @click="wizardStep += 1">{{ t('cargo.pricing.agmNextStep') }}</el-button>
        <el-button v-if="!wizardReadonly && wizardStep === 2" type="success" :loading="saving" @click="saveWizard">
          {{ t('cargo.common.save') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 提交前重叠协议检测与截断建议对话框（零 dangerouslyUseHTMLString） -->
    <el-dialog v-model="overlapDialogVisible" :title="t('cargo.pricing.agmOverlapDialogTitle')" width="700px">
      <el-alert
        v-if="overlapResult?.hasConflict"
        type="warning"
        :closable="false"
        :title="t('cargo.pricing.agmOverlapWarning')"
        style="margin-bottom: 12px"
      />
      <el-alert
        v-else
        type="success"
        :closable="false"
        :title="t('cargo.pricing.agmOverlapNone')"
        style="margin-bottom: 12px"
      />
      <el-table v-if="overlapResult?.conflicts?.length" :data="overlapResult.conflicts" border size="small">
        <el-table-column prop="conflictAgreementNo" :label="t('cargo.pricing.agmNo')" min-width="140" />
        <el-table-column prop="conflictAgreementName" :label="t('cargo.pricing.agmName')" min-width="160" />
        <el-table-column prop="suggestedTruncatedExpireDate" :label="t('cargo.pricing.agmTruncateDate')" width="130" />
        <el-table-column prop="overlapReason" :label="t('cargo.pricing.agmOverlapReason')" min-width="180" />
      </el-table>
      <template #footer>
        <el-button @click="overlapDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="confirmSubmitApproval">
          {{ t('cargo.pricing.agmConfirmSubmit') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 已发布协议删除审批理由对话框 -->
    <el-dialog v-model="deleteDialogVisible" :title="t('cargo.pricing.agmDeleteApprovalTitle')" width="520px">
      <p style="margin-bottom: 12px">{{ deleteTarget?.agreementNo }} — {{ deleteTarget?.agreementName }}</p>
      <el-input v-model="deleteReason" type="textarea" :rows="3" :placeholder="t('cargo.pricing.agmDeleteReasonPlaceholder')" />
      <template #footer>
        <el-button @click="deleteDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="danger" :loading="saving" @click="confirmSubmitDeleteApproval">
          {{ t('cargo.pricing.agmConfirmDeleteSubmit') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 精确绿红 Diff 抽屉 -->
    <AgreementDiffDrawer v-model:visible="diffDrawerVisible" :loading="diffLoading" :diff-result="diffResult" />

    <!-- 3 表发布读模型平铺行抽屉 -->
    <el-drawer v-model="publishedDrawerVisible" :title="`${t('cargo.pricing.agmPublishedRows')}: ${publishedAgreementNo}`" size="760px">
      <el-table :data="publishedRows" border size="small">
        <el-table-column prop="origin" :label="t('cargo.common.origin')" width="80" />
        <el-table-column prop="dest" :label="t('cargo.common.dest')" width="80" />
        <el-table-column prop="agentSixCode" :label="t('cargo.common.accAgentCode')" width="100" />
        <el-table-column prop="pricingMeth" :label="t('cargo.pricing.agmPricingMeth')" width="115" />
        <el-table-column prop="isAllIn" label="ALL_IN" width="75" align="center" />
        <el-table-column prop="currencyCode" :label="t('cargo.pricing.currencyCode')" width="75" />
        <el-table-column :label="t('cargo.pricing.agmEffectiveWindow')" min-width="180">
          <template #default="{ row }">{{ row.effectiveDate }} ~ {{ row.expireDate }}</template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 新增 L1 模板弹窗 -->
    <el-dialog v-model="l1DialogVisible" :title="t('cargo.pricing.agmAddTemplateL1')" width="480px">
      <el-form label-width="110px">
        <el-form-item :label="t('cargo.pricing.agmTemplateCode')">
          <el-input v-model="l1Form.templateCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.agmTemplateName')">
          <el-input v-model="l1Form.templateName" />
        </el-form-item>
        <el-form-item label="D/I">
          <el-select v-model="l1Form.di" style="width: 100%">
            <el-option label="I" value="I" />
            <el-option label="D" value="D" />
            <el-option label="ALL" value="ALL" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="l1DialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveL1">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增 L2 模板弹窗 -->
    <el-dialog v-model="l2DialogVisible" :title="t('cargo.pricing.agmAddTemplateL2')" width="520px">
      <el-form label-width="120px">
        <el-form-item :label="t('cargo.pricing.agmTemplateCode')">
          <el-input v-model="l2Form.templateCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.agmTemplateName')">
          <el-input v-model="l2Form.templateName" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.agmPricingMeth')">
          <el-select v-model="l2Form.pricingMeth" style="width: 100%">
            <el-option v-for="m in pricingMethOptions" :key="m.code" :label="m.label" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.agmPackageType')">
          <el-select v-model="l2Form.packageType" style="width: 100%">
            <el-option label="BULK" value="BULK" />
            <el-option label="ULD" value="ULD" />
            <el-option label="MIXED" value="MIXED" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.salesPolicy')">
          <el-input v-model="l2Form.defaultSalesPolicyCode" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="l2DialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveL2">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <PricingExcelImportDialog
      v-model:visible="importDialogVisible"
      biz-type="AGREEMENT"
      @committed="loadAgreements"
    />
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.header-actions {
  display: flex;
  gap: 10px;
}
.cargo-tabs {
  padding: 12px 18px 18px;
}
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
}
.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.template-grid {
  display: grid;
  gap: 14px;
}
.template-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  padding: 12px;
  display: grid;
  gap: 10px;
}
.template-card__header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.step-items {
  display: grid;
  gap: 14px;
}
.route-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 12px;
  display: grid;
  gap: 10px;
}
.route-card__top,
.sub-block__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.allin-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
}
</style>
