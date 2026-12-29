<script setup lang="ts">
/** TACT 公布运价、特货倍率、杂费服务费、账前/账后运单调整、指导价与 4 类算价规则管理页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import AwbThreePartInput from '@/components/cargo/AwbThreePartInput.vue'
import PricingExcelImportDialog from '@/components/cargo/PricingExcelImportDialog.vue'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'
import type { PricingImportBizType } from '@/api/pricing-import'
import {
  createAdditionalFee,
  createAwbAdjust,
  createExtraCharge,
  createMatchPriority,
  createSpecialCargo,
  createTactRate,
  deleteAdditionalFee,
  deleteAwbAdjust,
  deleteExtraCharge,
  deleteMatchPriority,
  deleteSpecialCargo,
  deleteTactRate,
  listAdjustThresholds,
  listBottomMatches,
  listGuideConfigs,
  listLinkageRules,
  listMatchPriorities,
  listTactExtraRules,
  pageAdditionalFees,
  pageAwbAdjusts,
  pageExtraCharges,
  pageGuideRates,
  pageSpecialCargos,
  pageTactRates,
  triggerGuideGenerate,
  type AdjustThresholdVO,
  type AwbAdditionalFeeVO,
  type AwbAdjustRateVO,
  type ExtraChargeRateVO,
  type GuideGenConfigVO,
  type GuideRateVO,
  type RuleBottomMatchVO,
  type RuleLinkageVO,
  type RuleMatchPriorityVO,
  type RuleTactExtraVO,
  type SpecialCargoRateVO,
  type TactRateVO,
} from '@/api/pricing-special'

const { t } = useI18n()
const activeTab = ref('tact')
const loading = ref(false)
const saving = ref(false)
const importDialogVisible = ref(false)
const importBizType = ref<PricingImportBizType>('TACT')

function openImportDialog(bizType: PricingImportBizType) {
  importBizType.value = bizType
  importDialogVisible.value = true
}

// 1. TACT
const tactRows = ref<TactRateVO[]>([])
const tactTotal = ref(0)
const tactQuery = reactive({ pageNum: 1, pageSize: 20, di: '', origin: '', dest: '', period: '' })
const tactDialog = ref(false)
const tactForm = reactive({
  sourceType: 'MANUAL',
  period: '202701',
  di: 'I',
  origin: 'PVG',
  dest: 'LAX',
  carrierCode: 'MU',
  cargoCode: '',
  parentCargoCode: '',
  rateClass: 'Q',
  weightBreak: '100',
  unitPrice: '29.80',
  currencyCode: 'CNY',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: new Date(Date.now() + 180 * 86400000).toISOString().slice(0, 10),
  status: 'ACTIVE',
  remark: '',
})

// 2. 特货倍率
const splRows = ref<SpecialCargoRateVO[]>([])
const splDialog = ref(false)
const splForm = reactive({
  splCode: 'PER',
  splName: 'PER',
  di: 'I',
  origin: '',
  dest: '',
  carrierCode: 'MU',
  nMultiplier: '1.5000',
  mMultiplier: '1.5000',
  agentMOverride: '',
  minChargeFloor: '500.00',
  currencyCode: 'CNY',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: new Date(Date.now() + 180 * 86400000).toISOString().slice(0, 10),
  status: 'ACTIVE',
  remark: '',
})

// 3. 杂费与服务费
const extraRows = ref<ExtraChargeRateVO[]>([])
const extraDialog = ref(false)
const extraForm = reactive({
  extraCode: 'MY',
  extraName: 'MY',
  chargeCategory: 'EXTRA',
  di: 'I',
  origin: 'PVG',
  dest: '',
  carrierCode: 'MU',
  splCode: '',
  chargeUnit: 'C',
  unitPrice: '3.20',
  minWeight: '0',
  minCharge: '50.00',
  maxCharge: '',
  currencyCode: 'CNY',
  effectiveDate: new Date().toISOString().slice(0, 10),
  expireDate: new Date(Date.now() + 180 * 86400000).toISOString().slice(0, 10),
  status: 'ACTIVE',
  remark: '',
})

// 4. 运单账前/账后/额外费用调整 & 阈值
const adjustRows = ref<AwbAdjustRateVO[]>([])
const additionalRows = ref<AwbAdditionalFeeVO[]>([])
const thresholdRows = ref<AdjustThresholdVO[]>([])
const adjustDialog = ref(false)
const adjustForm = reactive({
  adjustType: 'ZQ',
  awbPrefix: '112',
  awbNo: '',
  di: 'I',
  origin: 'PVG',
  dest: 'LAX',
  agentSixCode: 'AGT001',
  isAllIn: 0,
  adjustedUnitPrice: '18.50',
  adjustedCharge: '',
  currencyCode: 'CNY',
  reason: '',
  status: 'PUBLISHED',
})
const addFeeDialog = ref(false)
const addFeeForm = reactive({
  awbPrefix: '112',
  awbNo: '',
  extraCode: 'XH',
  amount: '180.00',
  currencyCode: 'CNY',
  reason: '',
  status: 'ACTIVE',
})

// 5. 指导价与自动生成
const guideRows = ref<GuideRateVO[]>([])
const guideConfigs = ref<GuideGenConfigVO[]>([])
const guideGenDate = ref(new Date().toISOString().slice(0, 10))

// 6. 4 类算价规则
const priorityRules = ref<RuleMatchPriorityVO[]>([])
const bottomRules = ref<RuleBottomMatchVO[]>([])
const tactExtraRules = ref<RuleTactExtraVO[]>([])
const linkageRules = ref<RuleLinkageVO[]>([])
const prioDialog = ref(false)
const prioForm = reactive({
  ruleCode: '',
  ruleName: '',
  di: 'I',
  policyType: 'CONTRACT',
  priorityOrder: 5,
  agmRuleMode: 'AA',
  status: 'ACTIVE',
  remark: '',
})

async function loadTact() {
  loading.value = true
  try {
    const res = await pageTactRates({
      pageNum: tactQuery.pageNum,
      pageSize: tactQuery.pageSize,
      di: tactQuery.di || undefined,
      origin: tactQuery.origin || undefined,
      dest: tactQuery.dest || undefined,
      period: tactQuery.period || undefined,
    })
    tactRows.value = res.data.data.records
    tactTotal.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

async function loadSpecialCargos() {
  loading.value = true
  try {
    splRows.value = (await pageSpecialCargos({ pageNum: 1, pageSize: 50 })).data.data.records
  } finally {
    loading.value = false
  }
}

async function loadExtraCharges() {
  loading.value = true
  try {
    extraRows.value = (await pageExtraCharges({ pageNum: 1, pageSize: 50 })).data.data.records
  } finally {
    loading.value = false
  }
}

async function loadAdjusts() {
  loading.value = true
  try {
    const [adj, add, thr] = await Promise.all([
      pageAwbAdjusts({ pageNum: 1, pageSize: 50 }),
      pageAdditionalFees({ pageNum: 1, pageSize: 50 }),
      listAdjustThresholds(),
    ])
    adjustRows.value = adj.data.data.records
    additionalRows.value = add.data.data.records
    thresholdRows.value = thr.data.data
  } finally {
    loading.value = false
  }
}

async function loadGuides() {
  loading.value = true
  try {
    const [rates, cfgs] = await Promise.all([
      pageGuideRates({ pageNum: 1, pageSize: 50 }),
      listGuideConfigs(),
    ])
    guideRows.value = rates.data.data.records
    guideConfigs.value = cfgs.data.data
  } finally {
    loading.value = false
  }
}

async function loadRules() {
  loading.value = true
  try {
    const [p, b, te, l] = await Promise.all([
      listMatchPriorities(),
      listBottomMatches(),
      listTactExtraRules(),
      listLinkageRules(),
    ])
    priorityRules.value = p.data.data
    bottomRules.value = b.data.data
    tactExtraRules.value = te.data.data
    linkageRules.value = l.data.data
  } finally {
    loading.value = false
  }
}

function handleTabChange(tab: string | number) {
  if (tab === 'tact') void loadTact()
  else if (tab === 'special') void loadSpecialCargos()
  else if (tab === 'extra') void loadExtraCharges()
  else if (tab === 'adjust') void loadAdjusts()
  else if (tab === 'guide') void loadGuides()
  else if (tab === 'rules') void loadRules()
}

async function saveTact() {
  saving.value = true
  try {
    await createTactRate({
      ...tactForm,
      weightBreak: tactForm.rateClass === 'M' ? null : tactForm.weightBreak,
    })
    ElMessage.success(t('cargo.common.saveSuccess'))
    tactDialog.value = false
    await loadTact()
  } finally {
    saving.value = false
  }
}

async function removeTact(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.specDeleteConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteTactRate(id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadTact()
}

async function saveSpl() {
  saving.value = true
  try {
    await createSpecialCargo({
      ...splForm,
      agentMOverride: splForm.agentMOverride || null,
      minChargeFloor: splForm.minChargeFloor || null,
    })
    ElMessage.success(t('cargo.common.saveSuccess'))
    splDialog.value = false
    await loadSpecialCargos()
  } finally {
    saving.value = false
  }
}

async function removeSpl(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.specDeleteConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteSpecialCargo(id)
  await loadSpecialCargos()
}

async function saveExtra() {
  saving.value = true
  try {
    await createExtraCharge({
      ...extraForm,
      minWeight: extraForm.minWeight || null,
      minCharge: extraForm.minCharge || null,
      maxCharge: extraForm.maxCharge || null,
    })
    ElMessage.success(t('cargo.common.saveSuccess'))
    extraDialog.value = false
    await loadExtraCharges()
  } finally {
    saving.value = false
  }
}

async function removeExtra(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.specDeleteConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteExtraCharge(id)
  await loadExtraCharges()
}

async function saveAdjust() {
  saving.value = true
  try {
    await createAwbAdjust({
      ...adjustForm,
      adjustedUnitPrice: adjustForm.adjustedUnitPrice || null,
      adjustedCharge: adjustForm.adjustedCharge || null,
    })
    ElMessage.success(t('cargo.common.saveSuccess'))
    adjustDialog.value = false
    await loadAdjusts()
  } finally {
    saving.value = false
  }
}

async function removeAdjust(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.specDeleteConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteAwbAdjust(id)
  await loadAdjusts()
}

async function saveAddFee() {
  saving.value = true
  try {
    await createAdditionalFee({ ...addFeeForm })
    ElMessage.success(t('cargo.common.saveSuccess'))
    addFeeDialog.value = false
    await loadAdjusts()
  } finally {
    saving.value = false
  }
}

async function removeAddFee(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.specDeleteConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteAdditionalFee(id)
  await loadAdjusts()
}

async function runGuideGenerate() {
  saving.value = true
  try {
    const res = await triggerGuideGenerate(guideGenDate.value)
    const s = res.data.data
    ElMessage.success(
      t('cargo.pricing.specGuideGenDone', {
        period: s.periodCode,
        generated: s.generatedCount,
        closed: s.closedPreviousCount,
      }),
    )
    await loadGuides()
  } finally {
    saving.value = false
  }
}

async function savePriorityRule() {
  saving.value = true
  try {
    await createMatchPriority({ ...prioForm })
    ElMessage.success(t('cargo.common.saveSuccess'))
    prioDialog.value = false
    await loadRules()
  } finally {
    saving.value = false
  }
}

async function removePriorityRule(id: number) {
  await ElMessageBox.confirm(t('cargo.pricing.specDeleteConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await deleteMatchPriority(id)
  await loadRules()
}

onMounted(() => {
  void loadTact()
})
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.specPageTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.specPageDesc') }}</p>
      </div>
      <el-button @click="handleTabChange(activeTab)">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <el-tabs v-model="activeTab" class="omni-bento-card cargo-tabs" @tab-change="handleTabChange">
      <!-- Tab 1: TACT 公布运价 -->
      <el-tab-pane :label="t('cargo.pricing.specTabTact')" name="tact">
        <div class="filter-bar">
          <el-select v-model="tactQuery.di" clearable :placeholder="t('cargo.common.di')" style="width: 110px">
            <el-option :label="t('cargo.common.international')" value="I" />
            <el-option :label="t('cargo.common.domestic')" value="D" />
          </el-select>
          <el-input v-model="tactQuery.origin" clearable :placeholder="t('cargo.common.origin')" style="width: 110px" />
          <el-input v-model="tactQuery.dest" clearable :placeholder="t('cargo.common.dest')" style="width: 110px" />
          <el-input v-model="tactQuery.period" clearable :placeholder="t('cargo.pricing.specPeriod')" style="width: 130px" />
          <el-button type="primary" @click="loadTact">{{ t('cargo.common.search') }}</el-button>
          <el-button v-permission="'pricing:tact:write'" type="success" @click="tactDialog = true">
            {{ t('cargo.pricing.specAddTact') }}
          </el-button>
          <el-button v-permission="'pricing:import:execute'" type="warning" plain @click="openImportDialog('TACT')">
            {{ t('cargo.pricing.impOpenBtn') }}
          </el-button>
        </div>
        <el-table v-loading="loading" :data="tactRows" border stripe>
          <el-table-column prop="period" :label="t('cargo.pricing.specPeriod')" width="90" />
          <el-table-column prop="sourceType" :label="t('cargo.pricing.sourceType')" width="90" />
          <el-table-column prop="di" label="D/I" width="60" align="center" />
          <el-table-column prop="origin" :label="t('cargo.common.origin')" width="80" />
          <el-table-column prop="dest" :label="t('cargo.common.dest')" width="80" />
          <el-table-column prop="carrierCode" :label="t('cargo.common.carrier')" width="85" />
          <el-table-column prop="cargoCode" :label="t('cargo.pricing.specCargoCode')" width="95" />
          <el-table-column prop="rateClass" :label="t('cargo.pricing.specRateClass')" width="80" align="center" />
          <el-table-column prop="weightBreak" :label="t('cargo.pricing.agmWeightBreak')" width="110" align="right" />
          <el-table-column prop="unitPrice" :label="t('cargo.pricing.unitPrice')" width="110" align="right" />
          <el-table-column prop="currencyCode" :label="t('cargo.pricing.currencyCode')" width="75" />
          <el-table-column :label="t('cargo.common.actions')" width="90" fixed="right">
            <template #default="{ row }">
              <el-button v-permission="'pricing:tact:write'" link type="danger" size="small" @click="removeTact(row.id)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pagination-bar">
          <el-pagination
            v-model:current-page="tactQuery.pageNum"
            v-model:page-size="tactQuery.pageSize"
            layout="total, prev, pager, next"
            :total="tactTotal"
            @current-change="loadTact"
          />
        </div>
      </el-tab-pane>

      <!-- Tab 2: 特货 N/M 倍率 -->
      <el-tab-pane :label="t('cargo.pricing.specTabSpecial')" name="special">
        <div class="filter-bar">
          <el-button v-permission="'pricing:tact:write'" type="primary" @click="splDialog = true">
            {{ t('cargo.pricing.specAddSpecial') }}
          </el-button>
        </div>
        <el-table v-loading="loading" :data="splRows" border stripe>
          <el-table-column prop="splCode" :label="t('cargo.common.sphcd')" width="100" />
          <el-table-column prop="splName" :label="t('cargo.pricing.specSplName')" min-width="140" />
          <el-table-column prop="di" label="D/I" width="65" align="center" />
          <el-table-column prop="carrierCode" :label="t('cargo.common.carrier')" width="85" />
          <el-table-column prop="nMultiplier" :label="t('cargo.pricing.specNMult')" width="110" align="right" />
          <el-table-column prop="mMultiplier" :label="t('cargo.pricing.specMMult')" width="110" align="right" />
          <el-table-column prop="agentMOverride" :label="t('cargo.pricing.specAgentMOverride')" width="120" align="right" />
          <el-table-column prop="minChargeFloor" :label="t('cargo.pricing.minCharge')" width="120" align="right" />
          <el-table-column :label="t('cargo.common.actions')" width="90">
            <template #default="{ row }">
              <el-button v-permission="'pricing:tact:write'" link type="danger" size="small" @click="removeSpl(row.id)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 3: 杂费与服务费 -->
      <el-tab-pane :label="t('cargo.pricing.specTabExtra')" name="extra">
        <div class="filter-bar">
          <el-button v-permission="'pricing:extra:write'" type="primary" @click="extraDialog = true">
            {{ t('cargo.pricing.specAddExtra') }}
          </el-button>
        </div>
        <el-table v-loading="loading" :data="extraRows" border stripe>
          <el-table-column prop="extraCode" :label="t('cargo.pricing.specExtraCode')" width="95" />
          <el-table-column prop="extraName" :label="t('cargo.pricing.specExtraName')" min-width="140" />
          <el-table-column prop="chargeCategory" :label="t('cargo.pricing.specCategory')" width="110" />
          <el-table-column prop="di" label="D/I" width="60" align="center" />
          <el-table-column prop="origin" :label="t('cargo.common.origin')" width="80" />
          <el-table-column prop="dest" :label="t('cargo.common.dest')" width="80" />
          <el-table-column prop="chargeUnit" :label="t('cargo.pricing.specChargeUnit')" width="90" align="center" />
          <el-table-column prop="unitPrice" :label="t('cargo.pricing.unitPrice')" width="100" align="right" />
          <el-table-column prop="minCharge" :label="t('cargo.pricing.minCharge')" width="100" align="right" />
          <el-table-column prop="maxCharge" :label="t('cargo.pricing.specMaxCharge')" width="100" align="right" />
          <el-table-column :label="t('cargo.common.actions')" width="90">
            <template #default="{ row }">
              <el-button v-permission="'pricing:extra:write'" link type="danger" size="small" @click="removeExtra(row.id)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 4: 账前/账后运单调整与额外费用 -->
      <el-tab-pane :label="t('cargo.pricing.specTabAdjust')" name="adjust">
        <div class="filter-bar">
          <el-button v-permission="'pricing:adjust:write'" type="primary" @click="adjustDialog = true">
            {{ t('cargo.pricing.specAddAdjust') }}
          </el-button>
          <el-button v-permission="'pricing:adjust:write'" type="warning" plain @click="addFeeDialog = true">
            {{ t('cargo.pricing.specAddAdditionalFee') }}
          </el-button>
        </div>

        <el-table v-loading="loading" :data="adjustRows" border stripe style="margin-bottom: 16px">
          <el-table-column prop="adjustNo" :label="t('cargo.pricing.specAdjustNo')" min-width="140" />
          <el-table-column prop="adjustType" :label="t('cargo.pricing.specAdjustType')" width="95" />
          <el-table-column :label="t('cargo.common.awbNo')" width="150">
            <template #default="{ row }">{{ row.awbPrefix }}-{{ row.awbNo }}</template>
          </el-table-column>
          <el-table-column :label="t('cargo.pricing.agmRouteKey')" width="110">
            <template #default="{ row }">{{ row.origin }}-{{ row.dest }}</template>
          </el-table-column>
          <el-table-column prop="adjustedUnitPrice" :label="t('cargo.pricing.unitPrice')" width="110" align="right" />
          <el-table-column prop="adjustedCharge" :label="t('cargo.pricing.totalCharge')" width="120" align="right" />
          <el-table-column prop="reason" :label="t('cargo.pricing.agmDeleteReason')" min-width="160" />
          <el-table-column prop="status" :label="t('cargo.common.status')" width="105" />
          <el-table-column :label="t('cargo.common.actions')" width="85">
            <template #default="{ row }">
              <el-button v-permission="'pricing:adjust:write'" link type="danger" size="small" @click="removeAdjust(row.id)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <h3 class="sub-title">{{ t('cargo.pricing.specAdditionalFees') }}</h3>
        <el-table :data="additionalRows" border size="small" style="margin-bottom: 16px">
          <el-table-column prop="feeNo" label="Fee No" min-width="140" />
          <el-table-column :label="t('cargo.common.awbNo')" width="145">
            <template #default="{ row }">{{ row.awbPrefix }}-{{ row.awbNo }}</template>
          </el-table-column>
          <el-table-column prop="extraCode" :label="t('cargo.pricing.specExtraCode')" width="95" />
          <el-table-column prop="amount" :label="t('cargo.pricing.totalCharge')" width="110" align="right" />
          <el-table-column prop="reason" :label="t('cargo.pricing.agmDeleteReason')" min-width="160" />
          <el-table-column :label="t('cargo.common.actions')" width="85">
            <template #default="{ row }">
              <el-button v-permission="'pricing:adjust:write'" link type="danger" size="small" @click="removeAddFee(row.id)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <h3 class="sub-title">{{ t('cargo.pricing.specThresholds') }}</h3>
        <el-table :data="thresholdRows" border size="small">
          <el-table-column prop="di" label="D/I" width="60" align="center" />
          <el-table-column prop="origin" :label="t('cargo.common.origin')" width="85" />
          <el-table-column prop="dest" :label="t('cargo.common.dest')" width="85" />
          <el-table-column prop="maxDiscountPct" :label="t('cargo.pricing.specMaxDiscount')" width="120" align="right" />
          <el-table-column prop="minUnitPrice" :label="t('cargo.pricing.specMinUnitPrice')" width="120" align="right" />
          <el-table-column prop="maxAdjustAmount" :label="t('cargo.pricing.specMaxAdjustAmount')" width="130" align="right" />
          <el-table-column prop="remark" :label="t('cargo.common.remark')" min-width="160" />
        </el-table>
      </el-tab-pane>

      <!-- Tab 5: 销售指导价与自动生成 -->
      <el-tab-pane :label="t('cargo.pricing.specTabGuide')" name="guide">
        <div class="filter-bar">
          <el-date-picker v-model="guideGenDate" type="date" :value-format="CARGO_DATE_FORMAT" />
          <el-button v-permission="'pricing:guide:write'" type="primary" :loading="saving" @click="runGuideGenerate">
            {{ t('cargo.pricing.specTriggerGuideGen') }}
          </el-button>
        </div>

        <el-table v-loading="loading" :data="guideRows" border stripe style="margin-bottom: 16px">
          <el-table-column prop="guideNo" :label="t('cargo.pricing.specGuideNo')" min-width="180" />
          <el-table-column prop="periodCode" :label="t('cargo.pricing.specPeriod')" width="90" />
          <el-table-column :label="t('cargo.pricing.agmRouteKey')" width="105">
            <template #default="{ row }">{{ row.origin }}-{{ row.dest }}</template>
          </el-table-column>
          <el-table-column prop="breakCode" :label="t('cargo.pricing.agmBreakCode')" width="90" />
          <el-table-column prop="guidePrice" :label="t('cargo.pricing.specGuidePrice')" width="110" align="right" />
          <el-table-column prop="minGuidePrice" :label="t('cargo.pricing.specMinGuidePrice')" width="115" align="right" />
          <el-table-column :label="t('cargo.pricing.agmEffectiveWindow')" min-width="185">
            <template #default="{ row }">{{ row.effectiveDate }} ~ {{ row.expireDate }}</template>
          </el-table-column>
          <el-table-column prop="sourceType" :label="t('cargo.pricing.sourceType')" width="100" />
        </el-table>

        <h3 class="sub-title">{{ t('cargo.pricing.specGuideConfigs') }}</h3>
        <el-table :data="guideConfigs" border size="small">
          <el-table-column prop="configCode" :label="t('cargo.pricing.specRuleCode')" min-width="160" />
          <el-table-column prop="origin" :label="t('cargo.common.origin')" width="80" />
          <el-table-column prop="dest" :label="t('cargo.common.dest')" width="80" />
          <el-table-column prop="quantilePct" :label="t('cargo.pricing.specQuantile')" width="105" align="right" />
          <el-table-column prop="floorRatio" :label="t('cargo.pricing.specFloorRatio')" width="105" align="right" />
          <el-table-column prop="validityDays" :label="t('cargo.pricing.specValidityDays')" width="100" align="right" />
        </el-table>
      </el-tab-pane>

      <!-- Tab 6: 4 类算价规则配置 -->
      <el-tab-pane :label="t('cargo.pricing.specTabRules')" name="rules">
        <div class="filter-bar">
          <el-button v-permission="'pricing:rule:write'" type="primary" @click="prioDialog = true">
            {{ t('cargo.pricing.specAddPriorityRule') }}
          </el-button>
        </div>

        <h3 class="sub-title">{{ t('cargo.pricing.specRulePriority') }}</h3>
        <el-table v-loading="loading" :data="priorityRules" border size="small" style="margin-bottom: 14px">
          <el-table-column prop="priorityOrder" :label="t('cargo.pricing.specPriorityOrder')" width="90" align="center" />
          <el-table-column prop="ruleCode" :label="t('cargo.pricing.specRuleCode')" min-width="150" />
          <el-table-column prop="ruleName" :label="t('cargo.pricing.specRuleName')" min-width="150" />
          <el-table-column prop="di" label="D/I" width="60" align="center" />
          <el-table-column prop="policyType" :label="t('cargo.pricing.policyType')" width="110" />
          <el-table-column prop="agmRuleMode" label="Mode" width="80" align="center" />
          <el-table-column :label="t('cargo.common.actions')" width="85">
            <template #default="{ row }">
              <el-button v-permission="'pricing:rule:write'" link type="danger" size="small" @click="removePriorityRule(row.id)">
                {{ t('cargo.common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <h3 class="sub-title">{{ t('cargo.pricing.specRuleBottom') }}</h3>
        <el-table :data="bottomRules" border size="small" style="margin-bottom: 14px">
          <el-table-column prop="ruleCode" :label="t('cargo.pricing.specRuleCode')" min-width="140" />
          <el-table-column prop="ruleName" :label="t('cargo.pricing.specRuleName')" min-width="150" />
          <el-table-column prop="salesPolicyCode" :label="t('cargo.common.salesPolicy')" width="110" />
          <el-table-column prop="exclusionAgmTypes" :label="t('cargo.pricing.specExclusionTypes')" min-width="150" />
        </el-table>

        <h3 class="sub-title">{{ t('cargo.pricing.specRuleTactExtra') }}</h3>
        <el-table :data="tactExtraRules" border size="small" style="margin-bottom: 14px">
          <el-table-column prop="ruleCode" :label="t('cargo.pricing.specRuleCode')" min-width="150" />
          <el-table-column prop="origin" :label="t('cargo.common.origin')" width="85" />
          <el-table-column prop="dest" :label="t('cargo.common.dest')" width="85" />
          <el-table-column prop="carrierCode" :label="t('cargo.common.carrier')" width="85" />
          <el-table-column prop="excludedExtraCodes" :label="t('cargo.pricing.specExcludedCodes')" min-width="160" />
        </el-table>

        <h3 class="sub-title">{{ t('cargo.pricing.specRuleLinkage') }}</h3>
        <el-table :data="linkageRules" border size="small">
          <el-table-column prop="ruleCode" :label="t('cargo.pricing.specRuleCode')" min-width="150" />
          <el-table-column prop="ruleName" :label="t('cargo.pricing.specRuleName')" min-width="160" />
          <el-table-column :label="t('cargo.pricing.specMainRoute')" width="120">
            <template #default="{ row }">{{ row.mainOrigin }}-{{ row.mainDest }}</template>
          </el-table-column>
          <el-table-column :label="t('cargo.pricing.specAddonRoute')" width="120">
            <template #default="{ row }">{{ row.addonOrigin }}-{{ row.addonDest }}</template>
          </el-table-column>
          <el-table-column prop="discountRate" :label="t('cargo.pricing.agmDiscountRate')" width="110" align="right" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 新增 TACT 弹窗 -->
    <el-dialog v-model="tactDialog" :title="t('cargo.pricing.specAddTact')" width="560px">
      <el-form label-width="115px">
        <el-form-item :label="t('cargo.pricing.specPeriod')"><el-input v-model="tactForm.period" /></el-form-item>
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="tactForm.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="tactForm.dest" /></el-form-item>
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="tactForm.carrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specRateClass')">
          <el-select v-model="tactForm.rateClass" style="width: 100%">
            <el-option label="M" value="M" />
            <el-option label="N" value="N" />
            <el-option label="Q" value="Q" />
            <el-option label="C" value="C" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.agmWeightBreak')"><el-input v-model="tactForm.weightBreak" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.unitPrice')"><el-input v-model="tactForm.unitPrice" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="tactDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveTact">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增特货倍率弹窗 -->
    <el-dialog v-model="splDialog" :title="t('cargo.pricing.specAddSpecial')" width="520px">
      <el-form label-width="120px">
        <el-form-item :label="t('cargo.common.sphcd')"><el-input v-model="splForm.splCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specSplName')"><el-input v-model="splForm.splName" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specNMult')"><el-input v-model="splForm.nMultiplier" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specMMult')"><el-input v-model="splForm.mMultiplier" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.minCharge')"><el-input v-model="splForm.minChargeFloor" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="splDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveSpl">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增杂费弹窗 -->
    <el-dialog v-model="extraDialog" :title="t('cargo.pricing.specAddExtra')" width="540px">
      <el-form label-width="120px">
        <el-form-item :label="t('cargo.pricing.specExtraCode')"><el-input v-model="extraForm.extraCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specExtraName')"><el-input v-model="extraForm.extraName" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specChargeUnit')">
          <el-select v-model="extraForm.chargeUnit" style="width: 100%">
            <el-option label="C" value="C" />
            <el-option label="J" value="J" />
            <el-option label="T" value="T" />
            <el-option label="K" value="K" />
            <el-option label="D" value="D" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.unitPrice')"><el-input v-model="extraForm.unitPrice" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.minCharge')"><el-input v-model="extraForm.minCharge" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="extraDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveExtra">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增运单调整弹窗（复用 3 段运单号粘贴组件） -->
    <el-dialog v-model="adjustDialog" :title="t('cargo.pricing.specAddAdjust')" width="580px">
      <el-form label-width="120px">
        <el-form-item :label="t('cargo.pricing.specAdjustType')">
          <el-select v-model="adjustForm.adjustType" style="width: 100%">
            <el-option label="ZQ" value="ZQ" />
            <el-option label="ZH" value="ZH" />
            <el-option label="SPAZQ" value="SPAZQ" />
            <el-option label="SPAZH" value="SPAZH" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.awbNo')">
          <AwbThreePartInput v-model:awb-prefix="adjustForm.awbPrefix" v-model:awb-no="adjustForm.awbNo" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="adjustForm.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="adjustForm.dest" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.unitPrice')"><el-input v-model="adjustForm.adjustedUnitPrice" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.agmDeleteReason')"><el-input v-model="adjustForm.reason" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveAdjust">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增单票额外费用弹窗 -->
    <el-dialog v-model="addFeeDialog" :title="t('cargo.pricing.specAddAdditionalFee')" width="540px">
      <el-form label-width="120px">
        <el-form-item :label="t('cargo.common.awbNo')">
          <AwbThreePartInput v-model:awb-prefix="addFeeForm.awbPrefix" v-model:awb-no="addFeeForm.awbNo" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.specExtraCode')"><el-input v-model="addFeeForm.extraCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.totalCharge')"><el-input v-model="addFeeForm.amount" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.agmDeleteReason')"><el-input v-model="addFeeForm.reason" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addFeeDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveAddFee">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 新增算价优先级规则弹窗 -->
    <el-dialog v-model="prioDialog" :title="t('cargo.pricing.specAddPriorityRule')" width="520px">
      <el-form label-width="120px">
        <el-form-item :label="t('cargo.pricing.specRuleCode')"><el-input v-model="prioForm.ruleCode" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specRuleName')"><el-input v-model="prioForm.ruleName" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.policyType')"><el-input v-model="prioForm.policyType" /></el-form-item>
        <el-form-item :label="t('cargo.pricing.specPriorityOrder')">
          <el-input-number v-model="prioForm.priorityOrder" :min="1" :max="20" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="prioDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="savePriorityRule">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <PricingExcelImportDialog
      v-model:visible="importDialogVisible"
      :biz-type="importBizType"
      @committed="handleTabChange(activeTab)"
    />
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-tabs {
  padding: 12px 18px 18px;
}
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
  align-items: center;
}
.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.sub-title {
  margin: 12px 0 8px;
  font-size: 14px;
  font-weight: 600;
}
</style>
