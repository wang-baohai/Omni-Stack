<script setup lang="ts">
/** 算价引擎 v2 增强试算台、国内票面价动态开关、6 页签运单诊断器与异常自愈监控台。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import AwbThreePartInput from '@/components/cargo/AwbThreePartInput.vue'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'
import {
  getCalcLogByTraceId,
  getFaceChargeStatus,
  pageCalcLogs,
  pageRateAbnormals,
  recalcRateAbnormal,
  resolveRateAbnormal,
  simulateRateV2,
  toggleFaceChargeSwitch,
  type ExtraChargeItemVO,
  type FaceChargeSwitchVO,
  type FreightCalcLogVO,
  type RateAbnormalVO,
  type RateCalcV2Request,
  type RateCalcV2Result,
  type SegmentCostVO,
  type TraceEntryVO,
} from '@/api/pricing-calc'

const router = useRouter()
const { t } = useI18n()

const activeTab = ref('sandbox')
const loading = ref(false)
const calculating = ref(false)

// 国内票面价动态开关
const faceSwitch = ref<FaceChargeSwitchVO>({ enabled: false, syncMode: 'LOCAL_ATOMIC', updatedAt: '' })

// 1. 增强试算台 v2
const calcForm = reactive<RateCalcV2Request>({
  awbPrefix: '112',
  awbNo: '',
  focFlag: false,
  di: 'I',
  origin: 'PVG',
  dest: 'LAX',
  carrierCode: 'MU',
  flightDate: new Date().toISOString().slice(0, 10),
  agentSixCode: 'AGT001',
  salesPolicyCode: '',
  productCode: 'GEN',
  cargoCode: '',
  splCodes: '',
  uldType: '',
  uldCount: 0,
  densityCode: '',
  pieces: 2,
  grossWeight: '120.000',
  volume: '0.600',
  targetCurrency: 'USD',
  areaCode: 'CN',
  agentFeeType: 'Y',
  grossFeeRate: '0.0500',
  invoiceWeightCharge: '',
})
const calcResult = ref<RateCalcV2Result | null>(null)

// 2. 算价追踪日志 + 6 页签诊断抽屉
const logs = ref<FreightCalcLogVO[]>([])
const logTotal = ref(0)
const logQuery = reactive({ pageNum: 1, pageSize: 20, awbNo: '', matchedRateType: '', calcStatus: '' })
const diagDrawerVisible = ref(false)
const diagTab = ref('basic')
const diagLog = ref<FreightCalcLogVO | null>(null)

const diagExtras = computed<ExtraChargeItemVO[]>(() => safeParseJson(diagLog.value?.extraDetailsJson, []))
const diagSegments = computed<SegmentCostVO[]>(() => safeParseJson(diagLog.value?.segmentAllocJson, []))
const diagTraces = computed<TraceEntryVO[]>(() => safeParseJson(diagLog.value?.filterTraceJson, []))

// 3. 异常队列
const abnormals = ref<RateAbnormalVO[]>([])
const abnormalTotal = ref(0)
const abnormalQuery = reactive({ pageNum: 1, pageSize: 20, abnormalType: '', status: '', awbNo: '' })

function safeParseJson<T>(raw: string | undefined, fallback: T): T {
  if (!raw) return fallback
  try {
    return JSON.parse(raw) as T
  } catch {
    return fallback
  }
}

async function loadFaceSwitch() {
  const res = await getFaceChargeStatus()
  faceSwitch.value = res.data.data
}

async function handleToggleFaceSwitch() {
  try {
    await ElMessageBox.confirm(t('cargo.pricing.calcFaceSwitchConfirm'), t('cargo.common.confirm'), { type: 'warning' })
    const res = await toggleFaceChargeSwitch()
    faceSwitch.value = res.data.data
    ElMessage.success(
      faceSwitch.value.enabled ? t('cargo.pricing.calcFaceSwitchOn') : t('cargo.pricing.calcFaceSwitchOff'),
    )
  } catch {
    // 取消或失败自动保持服务端状态
    await loadFaceSwitch()
  }
}

async function runSimulate() {
  calculating.value = true
  try {
    const payload: RateCalcV2Request = {
      ...calcForm,
      awbNo: calcForm.awbNo || undefined,
      salesPolicyCode: calcForm.salesPolicyCode || undefined,
      cargoCode: calcForm.cargoCode || undefined,
      splCodes: calcForm.splCodes || undefined,
      uldType: calcForm.uldType || undefined,
      densityCode: calcForm.densityCode || undefined,
      invoiceWeightCharge: calcForm.invoiceWeightCharge || undefined,
    }
    const res = await simulateRateV2(payload)
    calcResult.value = res.data.data
  } finally {
    calculating.value = false
  }
}

async function loadLogs() {
  loading.value = true
  try {
    const res = await pageCalcLogs({
      pageNum: logQuery.pageNum,
      pageSize: logQuery.pageSize,
      awbNo: logQuery.awbNo || undefined,
      matchedRateType: logQuery.matchedRateType || undefined,
      calcStatus: logQuery.calcStatus || undefined,
    })
    logs.value = res.data.data.records
    logTotal.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

async function openDiagnostic(traceId: string) {
  diagTab.value = 'basic'
  diagDrawerVisible.value = true
  const res = await getCalcLogByTraceId(traceId)
  diagLog.value = res.data.data
}

async function loadAbnormals() {
  loading.value = true
  try {
    const res = await pageRateAbnormals({
      pageNum: abnormalQuery.pageNum,
      pageSize: abnormalQuery.pageSize,
      abnormalType: abnormalQuery.abnormalType || undefined,
      status: abnormalQuery.status || undefined,
      awbNo: abnormalQuery.awbNo || undefined,
    })
    abnormals.value = res.data.data.records
    abnormalTotal.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

async function handleRecalcAbnormal(row: RateAbnormalVO) {
  loading.value = true
  try {
    const res = await recalcRateAbnormal(row.id)
    if (res.data.data.hasValidRate) {
      ElMessage.success(`${t('cargo.pricing.calcRecalcOk')}: ${res.data.data.traceId}`)
    } else {
      ElMessage.warning(res.data.data.message)
    }
    await loadAbnormals()
  } finally {
    loading.value = false
  }
}

async function handleIgnoreAbnormal(row: RateAbnormalVO) {
  await ElMessageBox.confirm(t('cargo.pricing.calcIgnoreConfirm'), t('cargo.common.confirm'), { type: 'warning' })
  await resolveRateAbnormal(row.id, { status: 'IGNORED', resolveRemark: 'MANUAL_IGNORE' })
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadAbnormals()
}

function drillToAgreement() {
  void router.push('/admin/pricing/agreement')
}

function handleTabChange(tab: string | number) {
  if (tab === 'logs') void loadLogs()
  else if (tab === 'abnormals') void loadAbnormals()
}

onMounted(() => {
  void loadFaceSwitch()
  void loadLogs()
})
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.calcPageTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.calcPageDesc') }}</p>
      </div>
      <div class="header-actions">
        <div class="face-switch-box">
          <span class="face-switch-label">{{ t('cargo.pricing.calcFaceSwitchLabel') }}</span>
          <el-tag :type="faceSwitch.enabled ? 'success' : 'info'" size="small">
            {{ faceSwitch.enabled ? 'ON' : 'OFF' }}
          </el-tag>
          <el-button
            v-permission="'pricing:calc:switch'"
            size="small"
            :type="faceSwitch.enabled ? 'warning' : 'primary'"
            plain
            @click="handleToggleFaceSwitch"
          >
            {{ t('cargo.pricing.calcFaceSwitchToggle') }}
          </el-button>
        </div>
      </div>
    </header>

    <el-tabs v-model="activeTab" class="omni-bento-card cargo-tabs" @tab-change="handleTabChange">
      <!-- Tab 1: 增强算价试算台 v2 -->
      <el-tab-pane :label="t('cargo.pricing.calcTabSandbox')" name="sandbox">
        <el-form label-width="120px" class="sandbox-form">
          <el-row :gutter="14">
            <el-col :span="8">
              <el-form-item :label="t('cargo.common.di')">
                <el-select v-model="calcForm.di" style="width: 100%">
                  <el-option :label="t('cargo.common.international')" value="I" />
                  <el-option :label="t('cargo.common.domestic')" value="D" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('cargo.common.origin')"><el-input v-model="calcForm.origin" /></el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item :label="t('cargo.common.dest')"><el-input v-model="calcForm.dest" /></el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item :label="t('cargo.common.awbNo')">
                <AwbThreePartInput
                  :awb-prefix="calcForm.awbPrefix || '112'"
                  :awb-no="calcForm.awbNo || ''"
                  @update:awb-prefix="(v: string) => { calcForm.awbPrefix = v }"
                  @update:awb-no="(v: string) => { calcForm.awbNo = v }"
                />
              </el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.common.flightDate')">
                <el-date-picker v-model="calcForm.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 100%" />
              </el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.common.accAgentCode')"><el-input v-model="calcForm.agentSixCode" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.common.weight')"><el-input v-model="calcForm.grossWeight" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.common.volume')"><el-input v-model="calcForm.volume" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.common.sphcd')"><el-input v-model="calcForm.splCodes" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.pricing.calcTargetCurrency')"><el-input v-model="calcForm.targetCurrency" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.pricing.uldType')"><el-input v-model="calcForm.uldType" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.pricing.agmDensityCode')"><el-input v-model="calcForm.densityCode" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.pricing.calcCommissionRate')"><el-input v-model="calcForm.grossFeeRate" /></el-form-item>
            </el-col>
            <el-col :span="6">
              <el-form-item :label="t('cargo.pricing.calcInvoiceCharge')"><el-input v-model="calcForm.invoiceWeightCharge" /></el-form-item>
            </el-col>
          </el-row>
          <div class="calc-actions">
            <el-button v-permission="'pricing:calc:execute'" type="primary" :loading="calculating" @click="runSimulate">
              {{ t('cargo.pricing.runCalc') }}
            </el-button>
          </div>
        </el-form>

        <div v-if="calcResult" class="calc-result-panel">
          <div class="result-summary-grid">
            <div class="summary-tile">
              <span>{{ t('cargo.pricing.calcTraceId') }}</span>
              <strong>{{ calcResult.traceId }}</strong>
            </div>
            <div class="summary-tile">
              <span>{{ t('cargo.pricing.calcMatchedType') }}</span>
              <strong>{{ calcResult.matchedRateType }} ({{ calcResult.actualRateClass || '-' }})</strong>
            </div>
            <div class="summary-tile">
              <span>{{ t('cargo.pricing.calcFreight') }}</span>
              <strong>{{ calcResult.freightCharge || '-' }} {{ calcResult.sourceCurrency }}</strong>
            </div>
            <div class="summary-tile">
              <span>{{ t('cargo.pricing.calcExtraTotal') }}</span>
              <strong>{{ calcResult.extraTotal }} {{ calcResult.sourceCurrency }}</strong>
            </div>
            <div class="summary-tile">
              <span>{{ t('cargo.pricing.calcCommission') }}</span>
              <strong>{{ calcResult.commissionAmount }} {{ calcResult.sourceCurrency }}</strong>
            </div>
            <div class="summary-tile">
              <span>{{ t('cargo.pricing.calcConvertedTotal') }}</span>
              <strong>{{ calcResult.convertedTotalCharge || '-' }} {{ calcResult.targetCurrency }}</strong>
            </div>
          </div>

          <el-table v-if="calcResult.extraCharges.length" :data="calcResult.extraCharges" border size="small" style="margin-top: 12px">
            <el-table-column prop="extraCode" :label="t('cargo.pricing.specExtraCode')" width="95" />
            <el-table-column prop="extraName" :label="t('cargo.pricing.specExtraName')" min-width="150" />
            <el-table-column prop="chargeUnit" :label="t('cargo.pricing.specChargeUnit')" width="90" align="center" />
            <el-table-column prop="quantity" :label="t('cargo.pricing.billableWeight')" width="110" align="right" />
            <el-table-column prop="unitPrice" :label="t('cargo.pricing.unitPrice')" width="110" align="right" />
            <el-table-column prop="amount" :label="t('cargo.pricing.totalCharge')" width="120" align="right" />
          </el-table>

          <pre class="trace-mono">{{ calcResult.filterTraces.map((e) => `#${e.seq} [${e.stage}/${e.subSession}] ${e.decision} -> ${e.detail}`).join('\n') }}</pre>
        </div>
      </el-tab-pane>

      <!-- Tab 2: 算价追踪日志与 6 页签运单诊断 -->
      <el-tab-pane :label="t('cargo.pricing.calcTabLogs')" name="logs">
        <div class="filter-bar">
          <el-input v-model="logQuery.awbNo" clearable :placeholder="t('cargo.common.awbNo')" style="width: 170px" />
          <el-select v-model="logQuery.calcStatus" clearable :placeholder="t('cargo.common.status')" style="width: 140px">
            <el-option label="SUCCESS" value="SUCCESS" />
            <el-option label="ABNORMAL" value="ABNORMAL" />
          </el-select>
          <el-button type="primary" @click="loadLogs">{{ t('cargo.common.search') }}</el-button>
        </div>

        <el-table v-loading="loading" :data="logs" border stripe>
          <el-table-column prop="traceId" :label="t('cargo.pricing.calcTraceId')" min-width="180" />
          <el-table-column :label="t('cargo.common.awbNo')" width="135">
            <template #default="{ row }">{{ row.awbNo ? `${row.awbPrefix}-${row.awbNo}` : '-' }}</template>
          </el-table-column>
          <el-table-column :label="t('cargo.pricing.agmRouteKey')" width="105">
            <template #default="{ row }">{{ row.origin }}-{{ row.dest }}</template>
          </el-table-column>
          <el-table-column prop="matchedRateType" :label="t('cargo.pricing.calcMatchedType')" width="120" />
          <el-table-column prop="freightCharge" :label="t('cargo.pricing.calcFreight')" width="105" align="right" />
          <el-table-column prop="extraTotal" :label="t('cargo.pricing.calcExtraTotal')" width="95" align="right" />
          <el-table-column prop="commissionAmount" :label="t('cargo.pricing.calcCommission')" width="95" align="right" />
          <el-table-column prop="calcStatus" :label="t('cargo.common.status')" width="100" align="center">
            <template #default="{ row }">
              <el-tag :type="row.calcStatus === 'SUCCESS' ? 'success' : 'danger'" size="small">{{ row.calcStatus }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('cargo.common.actions')" width="110" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openDiagnostic(row.traceId)">
                {{ t('cargo.pricing.calcOpenDiag') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pagination-bar">
          <el-pagination
            v-model:current-page="logQuery.pageNum"
            v-model:page-size="logQuery.pageSize"
            layout="total, prev, pager, next"
            :total="logTotal"
            @current-change="loadLogs"
          />
        </div>
      </el-tab-pane>

      <!-- Tab 3: 算价异常队列与一键重算 -->
      <el-tab-pane :label="t('cargo.pricing.calcTabAbnormals')" name="abnormals">
        <div class="filter-bar">
          <el-select v-model="abnormalQuery.abnormalType" clearable :placeholder="t('cargo.pricing.calcAbnormalType')" style="width: 160px">
            <el-option label="NO_RATE" value="NO_RATE" />
            <el-option label="NO_FX_RATE" value="NO_FX_RATE" />
            <el-option label="NO_EXTRA_RATE" value="NO_EXTRA_RATE" />
          </el-select>
          <el-select v-model="abnormalQuery.status" clearable :placeholder="t('cargo.common.status')" style="width: 140px">
            <el-option label="OPEN" value="OPEN" />
            <el-option label="RESOLVED" value="RESOLVED" />
            <el-option label="IGNORED" value="IGNORED" />
          </el-select>
          <el-button type="primary" @click="loadAbnormals">{{ t('cargo.common.search') }}</el-button>
        </div>

        <el-table v-loading="loading" :data="abnormals" border stripe>
          <el-table-column prop="abnormalNo" :label="t('cargo.pricing.calcAbnormalNo')" min-width="170" />
          <el-table-column prop="abnormalType" :label="t('cargo.pricing.calcAbnormalType')" width="125" />
          <el-table-column :label="t('cargo.pricing.agmRouteKey')" width="105">
            <template #default="{ row }">{{ row.origin }}-{{ row.dest }}</template>
          </el-table-column>
          <el-table-column prop="errorMessage" :label="t('cargo.pricing.calcErrorMsg')" min-width="200" />
          <el-table-column prop="status" :label="t('cargo.common.status')" width="105" align="center" />
          <el-table-column prop="retryCount" :label="t('cargo.pricing.calcRetryCount')" width="80" align="center" />
          <el-table-column :label="t('cargo.common.actions')" width="180" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="row.status === 'OPEN'"
                v-permission="'pricing:calc:abnormal'"
                link
                type="success"
                size="small"
                @click="handleRecalcAbnormal(row)"
              >
                {{ t('cargo.pricing.calcRecalcBtn') }}
              </el-button>
              <el-button
                v-if="row.status === 'OPEN'"
                v-permission="'pricing:calc:abnormal'"
                link
                type="warning"
                size="small"
                @click="handleIgnoreAbnormal(row)"
              >
                {{ t('cargo.pricing.calcIgnoreBtn') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pagination-bar">
          <el-pagination
            v-model:current-page="abnormalQuery.pageNum"
            v-model:page-size="abnormalQuery.pageSize"
            layout="total, prev, pager, next"
            :total="abnormalTotal"
            @current-change="loadAbnormals"
          />
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 6 页签运单诊断抽屉 -->
    <el-drawer v-model="diagDrawerVisible" :title="`${t('cargo.pricing.calcDiagTitle')} — ${diagLog?.traceId || ''}`" size="800px">
      <el-tabs v-if="diagLog" v-model="diagTab">
        <el-tab-pane :label="t('cargo.pricing.diagTab1Basic')" name="basic">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item :label="t('cargo.pricing.calcTraceId')">{{ diagLog.traceId }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.common.awbNo')">{{ diagLog.awbPrefix }}-{{ diagLog.awbNo }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.agmRouteKey')">{{ diagLog.origin }} → {{ diagLog.dest }} ({{ diagLog.di }})</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.billableWeight')">{{ diagLog.billableWeight }} kg</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.common.accAgentCode')">{{ diagLog.agentSixCode || '-' }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.calcFaceSwitchLabel')">{{ diagLog.faceChargeAdjusted ? 'YES' : 'NO' }}</el-descriptions-item>
          </el-descriptions>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.diagTab2Charges')" name="charges">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item :label="t('cargo.pricing.unitPrice')">{{ diagLog.unitPrice }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.calcFreight')">{{ diagLog.freightCharge }} {{ diagLog.currencyCode }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.calcExtraTotal')">{{ diagLog.extraTotal }} {{ diagLog.currencyCode }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.calcCommission')">{{ diagLog.commissionAmount }} {{ diagLog.currencyCode }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.totalCharge')">{{ diagLog.totalCharge }} {{ diagLog.currencyCode }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.exchangeRate')">{{ diagLog.exchangeRate }}</el-descriptions-item>
          </el-descriptions>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.diagTab3Extras')" name="extras">
          <el-table :data="diagExtras" border size="small">
            <el-table-column prop="extraCode" :label="t('cargo.pricing.specExtraCode')" width="90" />
            <el-table-column prop="extraName" :label="t('cargo.pricing.specExtraName')" min-width="140" />
            <el-table-column prop="chargeUnit" :label="t('cargo.pricing.specChargeUnit')" width="80" />
            <el-table-column prop="amount" :label="t('cargo.pricing.totalCharge')" width="110" align="right" />
            <el-table-column prop="source" :label="t('cargo.pricing.sourceType')" min-width="120" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.diagTab4Segments')" name="segments">
          <el-table :data="diagSegments" border size="small">
            <el-table-column prop="depAirportCode" :label="t('cargo.common.origin')" width="95" />
            <el-table-column prop="arrAirportCode" :label="t('cargo.common.dest')" width="95" />
            <el-table-column prop="shareRate" label="Share" width="100" align="right" />
            <el-table-column prop="segmentPrice" :label="t('cargo.pricing.unitPrice')" width="110" align="right" />
            <el-table-column prop="segmentFee" :label="t('cargo.pricing.totalCharge')" width="120" align="right" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.diagTab5Source')" name="source">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item :label="t('cargo.pricing.calcMatchedType')">{{ diagLog.matchedRateType }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.agmNo')">{{ diagLog.matchedAgreementNo || '-' }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.agmPricingMeth')">{{ diagLog.pricingMeth || '-' }}</el-descriptions-item>
            <el-descriptions-item :label="t('cargo.pricing.specRateClass')">{{ diagLog.actualRateClass || '-' }}</el-descriptions-item>
          </el-descriptions>
          <div style="margin-top: 14px">
            <el-button type="primary" plain size="small" @click="drillToAgreement">
              {{ t('cargo.pricing.calcDrillAgreement') }}
            </el-button>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.diagTab6Trace')" name="trace">
          <pre class="trace-mono">{{ diagTraces.map((e) => `#${e.seq} [${e.stage}/${e.subSession}] ${e.decision} -> ${e.detail}`).join('\n') }}</pre>
        </el-tab-pane>
      </el-tabs>
    </el-drawer>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}
.face-switch-box {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 8px;
  border: 1px solid var(--el-border-color-lighter);
}
.face-switch-label {
  font-size: 13px;
  font-weight: 500;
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
.calc-actions {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 14px;
}
.result-summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
  gap: 10px;
}
.summary-tile {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 10px 12px;
  display: grid;
  gap: 4px;
}
.summary-tile span {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.trace-mono {
  margin-top: 12px;
  padding: 12px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 1.55;
  overflow-x: auto;
  white-space: pre-wrap;
}
.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
