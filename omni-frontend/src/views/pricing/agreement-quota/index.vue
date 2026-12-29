<script setup lang="ts">
/** 协议考核量全景工作台：协议台账 CRUD、多周期三口径完成进度、延期/减免/错账三调整池、空舱违约金与 EQ 合并导出。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createAgreementQuota,
  deleteAgreementQuota,
  pageAgreementQuotas,
  updateAgreementQuota,
  type AgreementQuotaSavePayload,
  type PrcAgreementQuotaVO,
} from '@/api/pricing'
import {
  batchActionQuotaReliefs,
  createQuotaRelief,
  downloadEqCsv,
  generatePenaltyBills,
  listPenaltyRules,
  listQuotaAwbDetails,
  listQuotaPeriods,
  pagePenaltyRecords,
  pageQuotaReliefs,
  queryEqMergedRows,
  type EqMergedRowVO,
  type PenaltyRecordVO,
  type PenaltyRuleVO,
  type QuotaAwbDetailVO,
  type QuotaPeriodItemVO,
  type QuotaReliefVO,
} from '@/api/pricing-quota-assessment'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('quotas')
const loading = ref(false)
const saving = ref(false)

// 1. 协议考核量台账
const rows = ref<PrcAgreementQuotaVO[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 20, agentSixCode: '', salesPolicyCode: '' })
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const form = reactive<AgreementQuotaSavePayload>({
  agreementNo: '',
  agentSixCode: 'AGT001',
  vipCode: '',
  salesPolicyCode: 'CONTRACT',
  origin: 'PVG',
  dest: 'LAX',
  transAirports: '',
  flightNo: '',
  commodityCode: '',
  splCode: '',
  periodType: 'WHOLEMON',
  checkType: '03',
  checkDate: '',
  agreedWeight: '50000.000',
  dailyPlannedWeight: '5000.000',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: '',
  status: 'ACTIVE',
})

// 2. 多周期三口径与运单明细
const periodItems = ref<QuotaPeriodItemVO[]>([])
const awbDetails = ref<QuotaAwbDetailVO[]>([])

// 3. 三类调整池（DELAY / REDUCTION / WRONG_ACCOUNT）
const reliefs = ref<QuotaReliefVO[]>([])
const reliefFilter = reactive({ reliefType: '', status: '' })
const reliefDialog = ref(false)
const reliefForm = reactive({
  quotaId: 0,
  reliefType: 'REDUCTION' as 'DELAY' | 'REDUCTION' | 'WRONG_ACCOUNT',
  awbNo: '',
  reliefWeight: '1000.000',
  extendDays: 0,
  reason: '',
})

// 4. 空舱违约金规则与账单
const penaltyRules = ref<PenaltyRuleVO[]>([])
const penaltyRecords = ref<PenaltyRecordVO[]>([])
const penaltyRange = reactive({
  startDate: new Date(Date.now() - 25 * 86400000).toISOString().slice(0, 10),
  endDate: new Date().toISOString().slice(0, 10),
})

// 5. EQ 合并清单
const eqRows = ref<EqMergedRowVO[]>([])
const eqPolicyFilter = ref('')

async function loadTable() {
  loading.value = true
  try {
    const res = await pageAgreementQuotas({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      agentSixCode: query.agentSixCode.trim() || undefined,
      salesPolicyCode: query.salesPolicyCode.trim() || undefined,
    })
    rows.value = res.data.data.records
    total.value = res.data.data.total
    if (!reliefForm.quotaId && rows.value.length > 0 && rows.value[0]) {
      reliefForm.quotaId = rows.value[0].id
    }
  } finally {
    loading.value = false
  }
}

async function loadPeriodsAndAwbs() {
  loading.value = true
  try {
    const [p, a] = await Promise.all([listQuotaPeriods(), listQuotaAwbDetails()])
    periodItems.value = p.data.data
    awbDetails.value = a.data.data
  } finally {
    loading.value = false
  }
}

async function loadReliefs() {
  loading.value = true
  try {
    const res = await pageQuotaReliefs({
      pageNum: 1,
      pageSize: 50,
      reliefType: reliefFilter.reliefType || undefined,
      status: reliefFilter.status || undefined,
    })
    reliefs.value = res.data.data.records
  } finally {
    loading.value = false
  }
}

async function loadPenalties() {
  loading.value = true
  try {
    const [r, b] = await Promise.all([listPenaltyRules(), pagePenaltyRecords({ pageNum: 1, pageSize: 50 })])
    penaltyRules.value = r.data.data
    penaltyRecords.value = b.data.data.records
  } finally {
    loading.value = false
  }
}

async function loadEqRows() {
  loading.value = true
  try {
    const res = await queryEqMergedRows({ policyType: eqPolicyFilter.value || undefined })
    eqRows.value = res.data.data
  } finally {
    loading.value = false
  }
}

function handleTabChange(tab: string | number) {
  if (tab === 'quotas') void loadTable()
  else if (tab === 'periods') void loadPeriodsAndAwbs()
  else if (tab === 'reliefs') void loadReliefs()
  else if (tab === 'penalties') void loadPenalties()
  else if (tab === 'eq') void loadEqRows()
}

function handleSearch() {
  query.pageNum = 1
  void loadTable()
}

function handleReset() {
  query.agentSixCode = ''
  query.salesPolicyCode = ''
  query.pageNum = 1
  void loadTable()
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    agreementNo: '',
    agentSixCode: 'AGT001',
    vipCode: '',
    salesPolicyCode: 'CONTRACT',
    origin: 'PVG',
    dest: 'LAX',
    transAirports: '',
    flightNo: '',
    commodityCode: '',
    splCode: '',
    periodType: 'WHOLEMON',
    checkType: '03',
    checkDate: '',
    agreedWeight: '50000.000',
    dailyPlannedWeight: '5000.000',
    effectiveDate: new Date().toISOString().slice(0, 10),
    expireDate: '',
    status: 'ACTIVE',
  })
  dialogVisible.value = true
}

function openEdit(row: PrcAgreementQuotaVO) {
  editingId.value = row.id
  Object.assign(form, {
    agreementNo: row.agreementNo,
    agentSixCode: row.agentSixCode,
    vipCode: row.vipCode ?? '',
    salesPolicyCode: row.salesPolicyCode,
    origin: row.origin,
    dest: row.dest,
    transAirports: row.transAirports ?? '',
    flightNo: row.flightNo ?? '',
    commodityCode: row.commodityCode ?? '',
    splCode: row.splCode ?? '',
    periodType: row.periodType,
    checkType: row.checkType,
    checkDate: row.checkDate ?? '',
    agreedWeight: String(row.agreedWeight ?? '0.000'),
    dailyPlannedWeight: row.dailyPlannedWeight != null ? String(row.dailyPlannedWeight) : '',
    effectiveDate: row.effectiveDate,
    expireDate: row.expireDate ?? '',
    status: row.status,
  })
  dialogVisible.value = true
}

async function submitForm() {
  saving.value = true
  try {
    const payload: AgreementQuotaSavePayload = {
      agreementNo: form.agreementNo.trim(),
      agentSixCode: form.agentSixCode.trim().toUpperCase(),
      vipCode: form.vipCode?.trim() || undefined,
      salesPolicyCode: form.salesPolicyCode.trim().toUpperCase(),
      origin: form.origin.trim().toUpperCase(),
      dest: form.dest.trim().toUpperCase(),
      transAirports: form.transAirports?.trim() || undefined,
      flightNo: form.flightNo?.trim() || undefined,
      commodityCode: form.commodityCode?.trim() || undefined,
      splCode: form.splCode?.trim() || undefined,
      periodType: form.periodType,
      checkType: form.checkType,
      checkDate: form.checkDate || undefined,
      agreedWeight: form.agreedWeight.trim(),
      dailyPlannedWeight: form.dailyPlannedWeight?.trim() || undefined,
      effectiveDate: form.effectiveDate,
      expireDate: form.expireDate || undefined,
      status: form.status,
    }
    if (editingId.value) {
      await updateAgreementQuota(editingId.value, payload)
    } else {
      await createAgreementQuota(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    dialogVisible.value = false
    await loadTable()
  } finally {
    saving.value = false
  }
}

async function handleDelete(row: PrcAgreementQuotaVO) {
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: row.agreementNo }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteAgreementQuota(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadTable()
}

async function saveRelief() {
  saving.value = true
  try {
    await createQuotaRelief({ ...reliefForm, awbNo: reliefForm.awbNo || undefined })
    ElMessage.success(t('cargo.common.saveSuccess'))
    reliefDialog.value = false
    await loadReliefs()
  } finally {
    saving.value = false
  }
}

async function approveRelief(id: number) {
  await batchActionQuotaReliefs([id], 'APPROVE')
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadReliefs()
}

async function rejectRelief(id: number) {
  await batchActionQuotaReliefs([id], 'REJECT')
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadReliefs()
}

async function runGeneratePenalties() {
  saving.value = true
  try {
    const res = await generatePenaltyBills({
      startDate: penaltyRange.startDate,
      endDate: penaltyRange.endDate,
    })
    ElMessage.success(t('cargo.pricing.qaPenaltyGenerated', { count: res.data.data.length }))
    await loadPenalties()
  } finally {
    saving.value = false
  }
}

async function handleExportEq() {
  await downloadEqCsv({ policyType: eqPolicyFilter.value || undefined })
}

function pctNum(rate: string): number {
  const v = Math.round(Number(rate || 0) * 100)
  return Math.max(0, Math.min(100, Number.isFinite(v) ? v : 0))
}

onMounted(() => {
  void loadTable()
})
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.quotaTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.quotaDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'pricing:quota:write'" type="primary" @click="openCreate">
          {{ t('cargo.pricing.createQuota') }}
        </el-button>
        <el-button @click="handleTabChange(activeTab)">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-tabs v-model="activeTab" class="omni-bento-card cargo-tabs" @tab-change="handleTabChange">
      <!-- Tab 1: 协议考核量台账 -->
      <el-tab-pane :label="t('cargo.pricing.qaTabQuotas')" name="quotas">
        <el-form :inline="true" :model="query" class="cargo-filter-bar">
          <el-form-item :label="t('cargo.common.accAgentCode')">
            <el-input v-model="query.agentSixCode" clearable style="width: 140px" />
          </el-form-item>
          <el-form-item :label="t('cargo.common.salesPolicy')">
            <el-input v-model="query.salesPolicyCode" clearable style="width: 140px" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="handleSearch">{{ t('cargo.common.search') }}</el-button>
            <el-button @click="handleReset">{{ t('cargo.common.reset') }}</el-button>
          </el-form-item>
        </el-form>

        <el-table v-loading="loading" :data="rows" stripe border>
          <el-table-column :label="t('cargo.pricing.agreementNo')" prop="agreementNo" min-width="150" />
          <el-table-column :label="t('cargo.common.accAgentCode')" prop="agentSixCode" width="110" />
          <el-table-column :label="t('cargo.common.salesPolicy')" prop="salesPolicyCode" width="115" />
          <el-table-column :label="t('cargo.common.origin')" prop="origin" width="85" />
          <el-table-column :label="t('cargo.common.dest')" prop="dest" width="85" />
          <el-table-column :label="t('cargo.pricing.periodType')" prop="periodType" width="105" />
          <el-table-column :label="t('cargo.pricing.agreedWeight')" prop="agreedWeight" width="120" />
          <el-table-column :label="t('cargo.pricing.completedWeight')" prop="completedWeight" width="120" />
          <el-table-column :label="t('cargo.common.status')" prop="status" width="90" />
          <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
            <template #default="{ row }">
              <el-button v-permission="'pricing:quota:write'" link type="primary" @click="openEdit(row)">
                {{ t('cargo.common.edit') }}
              </el-button>
              <el-button v-permission="'pricing:quota:write'" link type="danger" @click="handleDelete(row)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="cargo-pagination">
          <el-pagination
            v-model:current-page="query.pageNum"
            v-model:page-size="query.pageSize"
            :total="total"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            @current-change="loadTable"
            @size-change="handleSearch"
          />
        </div>
      </el-tab-pane>

      <!-- Tab 2: 多周期三口径与运单明细 -->
      <el-tab-pane :label="t('cargo.pricing.qaTabPeriods')" name="periods">
        <el-table v-loading="loading" :data="periodItems" border stripe style="margin-bottom: 14px">
          <el-table-column prop="periodCode" :label="t('cargo.pricing.specPeriod')" width="110" />
          <el-table-column prop="plannedWeight" :label="t('cargo.pricing.agreedWeight')" width="120" align="right" />
          <el-table-column prop="marketCompletedWeight" :label="t('cargo.pricing.qaMarketWeight')" width="120" align="right" />
          <el-table-column prop="financeCompletedWeight" :label="t('cargo.pricing.qaFinanceWeight')" width="120" align="right" />
          <el-table-column prop="bookingCompletedWeight" :label="t('cargo.pricing.qaBookingWeight')" width="120" align="right" />
          <el-table-column :label="t('cargo.pricing.qaAchievement')" min-width="180">
            <template #default="{ row }">
              <el-progress :percentage="pctNum(row.achievementRate)" />
            </template>
          </el-table-column>
        </el-table>

        <el-table :data="awbDetails" border size="small">
          <el-table-column prop="fltId" label="Flight ID" width="130" />
          <el-table-column prop="flightNo" :label="t('cargo.common.flightNo')" width="100" />
          <el-table-column prop="policyType" :label="t('cargo.pricing.policyType')" width="100" />
          <el-table-column :label="t('cargo.common.awbNo')" width="145">
            <template #default="{ row }">{{ row.awbPrefix }}-{{ row.awbNo }}</template>
          </el-table-column>
          <el-table-column prop="blnUld" label="BLN ULD" width="90" align="right" />
          <el-table-column prop="blnPivotWeight" :label="t('cargo.pricing.pivotWeight')" width="115" align="right" />
          <el-table-column prop="actualWeight" :label="t('cargo.common.weight')" width="115" align="right" />
          <el-table-column prop="segmentStatus" :label="t('cargo.common.status')" width="80" align="center" />
        </el-table>
      </el-tab-pane>

      <!-- Tab 3: 延期/减免/错账三调整池 -->
      <el-tab-pane :label="t('cargo.pricing.qaTabReliefs')" name="reliefs">
        <div class="cargo-filter-bar" style="display: flex; gap: 10px; flex-wrap: wrap">
          <el-select v-model="reliefFilter.reliefType" clearable :placeholder="t('cargo.pricing.qaReliefType')" style="width: 170px">
            <el-option label="DELAY" value="DELAY" />
            <el-option label="REDUCTION" value="REDUCTION" />
            <el-option label="WRONG_ACCOUNT" value="WRONG_ACCOUNT" />
          </el-select>
          <el-button type="primary" @click="loadReliefs">{{ t('cargo.common.search') }}</el-button>
          <el-button v-permission="'pricing:quota:relief'" type="success" @click="reliefDialog = true">
            {{ t('cargo.pricing.qaAddRelief') }}
          </el-button>
        </div>

        <el-table v-loading="loading" :data="reliefs" border stripe>
          <el-table-column prop="reliefNo" :label="t('cargo.pricing.qaReliefNo')" min-width="150" />
          <el-table-column prop="reliefType" :label="t('cargo.pricing.qaReliefType')" width="140" />
          <el-table-column prop="reliefWeight" :label="t('cargo.pricing.qaReliefWeight')" width="120" align="right" />
          <el-table-column prop="extendDays" :label="t('cargo.pricing.qaExtendDays')" width="95" align="right" />
          <el-table-column prop="reason" :label="t('cargo.pricing.agmDeleteReason')" min-width="180" />
          <el-table-column prop="status" :label="t('cargo.common.status')" width="105" />
          <el-table-column :label="t('cargo.common.actions')" width="160" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="row.status !== 'APPROVED'"
                v-permission="'pricing:quota:relief'"
                link
                type="success"
                size="small"
                @click="approveRelief(row.id)"
              >
                {{ t('cargo.pricing.qaApprove') }}
              </el-button>
              <el-button
                v-if="row.status !== 'APPROVED'"
                v-permission="'pricing:quota:relief'"
                link
                type="danger"
                size="small"
                @click="rejectRelief(row.id)"
              >
                {{ t('cargo.pricing.qaReject') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 4: 空舱违约金规则与账单 -->
      <el-tab-pane :label="t('cargo.pricing.qaTabPenalties')" name="penalties">
        <div class="cargo-filter-bar" style="display: flex; gap: 10px; flex-wrap: wrap; align-items: center">
          <el-date-picker v-model="penaltyRange.startDate" type="date" :value-format="CARGO_DATE_FORMAT" />
          <el-date-picker v-model="penaltyRange.endDate" type="date" :value-format="CARGO_DATE_FORMAT" />
          <el-button v-permission="'pricing:quota:penalty'" type="primary" :loading="saving" @click="runGeneratePenalties">
            {{ t('cargo.pricing.qaGeneratePenalty') }}
          </el-button>
        </div>

        <el-table :data="penaltyRules" border size="small" style="margin-bottom: 14px">
          <el-table-column prop="ruleCode" :label="t('cargo.pricing.specRuleCode')" width="150" />
          <el-table-column prop="ruleName" :label="t('cargo.pricing.specRuleName')" min-width="170" />
          <el-table-column prop="calcMode" :label="t('cargo.pricing.agmPricingMeth')" width="135" />
          <el-table-column prop="fixedUnitPrice" :label="t('cargo.pricing.unitPrice')" width="105" align="right" />
          <el-table-column prop="refPricePct" :label="t('cargo.pricing.qaRefPct')" width="100" align="right" />
          <el-table-column prop="graceThresholdPct" :label="t('cargo.pricing.qaGracePct')" width="105" align="right" />
        </el-table>

        <el-table v-loading="loading" :data="penaltyRecords" border stripe>
          <el-table-column prop="billNo" :label="t('cargo.pricing.qaBillNo')" min-width="170" />
          <el-table-column prop="agreementNo" :label="t('cargo.pricing.agreementNo')" width="140" />
          <el-table-column prop="agentSixCode" :label="t('cargo.common.accAgentCode')" width="105" />
          <el-table-column prop="shortfallWeight" :label="t('cargo.pricing.qaShortfall')" width="120" align="right" />
          <el-table-column prop="penaltyAmount" :label="t('cargo.pricing.qaPenaltyAmount')" width="125" align="right" />
          <el-table-column prop="status" :label="t('cargo.common.status')" width="105" />
        </el-table>
      </el-tab-pane>

      <!-- Tab 5: EQ 合并清单与导出 -->
      <el-tab-pane :label="t('cargo.pricing.qaTabEq')" name="eq">
        <div class="cargo-filter-bar" style="display: flex; gap: 10px; flex-wrap: wrap">
          <el-input v-model="eqPolicyFilter" clearable :placeholder="t('cargo.pricing.policyType')" style="width: 160px" />
          <el-button type="primary" @click="loadEqRows">{{ t('cargo.common.search') }}</el-button>
          <el-button v-permission="'pricing:quota:penalty'" type="success" @click="handleExportEq">
            {{ t('cargo.pricing.qaExportEq') }}
          </el-button>
        </div>

        <el-table v-loading="loading" :data="eqRows" border stripe>
          <el-table-column prop="fltId" label="Flight ID" width="140" />
          <el-table-column prop="flightNo" :label="t('cargo.common.flightNo')" width="100" />
          <el-table-column prop="flightDate" :label="t('cargo.common.flightDate')" width="115" />
          <el-table-column :label="t('cargo.pricing.policyType')" min-width="130">
            <template #default="{ row }">{{ row.policyTypes.join(' / ') }}</template>
          </el-table-column>
          <el-table-column prop="totalBlnUld" label="BLN ULD" width="95" align="right" />
          <el-table-column prop="mergedBlnPivotWeight" :label="t('cargo.pricing.pivotWeight')" width="125" align="right" />
          <el-table-column prop="mergedBlnWeightDiff" label="Diff(kg)" width="110" align="right" />
          <el-table-column prop="totalActualWeight" :label="t('cargo.common.weight')" width="120" align="right" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 新建/编辑协议考核量弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? t('cargo.pricing.editQuota') : t('cargo.pricing.createQuota')"
      width="680px"
    >
      <el-form :model="form" label-width="125px" class="cargo-dialog-grid">
        <el-form-item :label="t('cargo.pricing.agreementNo')"><el-input v-model="form.agreementNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.accAgentCode')"><el-input v-model="form.agentSixCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.salesPolicy')"><el-input v-model="form.salesPolicyCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.vipCode')"><el-input v-model="form.vipCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="form.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="form.dest" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.periodType')">
          <el-select v-model="form.periodType" style="width: 100%">
            <el-option label="WEEK" value="WEEK" />
            <el-option label="HALFMON" value="HALFMON" />
            <el-option label="WHOLEMON" value="WHOLEMON" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.checkType')">
          <el-select v-model="form.checkType" style="width: 100%">
            <el-option label="01" value="01" />
            <el-option label="03" value="03" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.agreedWeight')"><el-input v-model="form.agreedWeight" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.dailyPlannedWeight')"><el-input v-model="form.dailyPlannedWeight" /></el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker v-model="form.effectiveDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.endDate')">
          <el-date-picker v-model="form.expireDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增调整池申请弹窗 -->
    <el-dialog v-model="reliefDialog" :title="t('cargo.pricing.qaAddRelief')" width="520px">
      <el-form label-width="115px">
        <el-form-item :label="t('cargo.pricing.qaReliefType')">
          <el-select v-model="reliefForm.reliefType" style="width: 100%">
            <el-option label="DELAY" value="DELAY" />
            <el-option label="REDUCTION" value="REDUCTION" />
            <el-option label="WRONG_ACCOUNT" value="WRONG_ACCOUNT" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.qaReliefWeight')"><el-input v-model="reliefForm.reliefWeight" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.qaExtendDays')"><el-input-number v-model="reliefForm.extendDays" :min="0" :max="90" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.agmDeleteReason')"><el-input v-model="reliefForm.reason" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reliefDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveRelief">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-actions {
  display: flex;
  gap: 8px;
}
.cargo-tabs {
  padding: 12px 18px 18px;
}
.cargo-filter-bar {
  margin-bottom: 12px;
}
.cargo-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.cargo-dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
}
</style>
