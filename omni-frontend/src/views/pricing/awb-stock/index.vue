<script setup lang="ts">
/** 112 票证号段与 SLM 航班变动成本管理页（含 3 段运单号粘贴校验与全量 CRUD）。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createAwbStockRange,
  createFlightCost,
  deleteAwbStockRange,
  deleteFlightCost,
  pageAwbStockRanges,
  pageFlightCosts,
  updateAwbStockRange,
  updateFlightCost,
  validateAwbStock,
  type AwbStockRangeSavePayload,
  type FlightCostSavePayload,
  type PrcAwbStockRangeVO,
  type PrcFlightCostVO,
} from '@/api/pricing'
import AwbThreePartInput from '@/components/cargo/AwbThreePartInput.vue'
import { CARGO_DATE_FORMAT, isValidAwbMod7 } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('awb')
const loading = ref(false)
const saving = ref(false)
const ranges = ref<PrcAwbStockRangeVO[]>([])
const rangeTotal = ref(0)
const costs = ref<PrcFlightCostVO[]>([])
const costTotal = ref(0)

const rangeQuery = reactive({
  pageNum: 1,
  pageSize: 20,
  agentSixCode: '',
  di: '',
})

const costQuery = reactive({
  pageNum: 1,
  pageSize: 20,
  carrierCode: '',
  flightNo: '',
})

const checkForm = reactive({
  awbPrefix: '112',
  awbNo: '10000012',
  agentSixCode: 'AGT001',
  di: 'I',
})

// 112 号段弹窗
const rangeDialogVisible = ref(false)
const editingRangeId = ref<number | null>(null)
const rangeForm = reactive<AwbStockRangeSavePayload>({
  awbPrefix: '112',
  ticketFrom: 1100000,
  ticketTo: 1100999,
  agentSixCode: 'AGT001',
  iataCode: '',
  di: 'I',
  status: 'ACTIVE',
})

// 航班变动成本弹窗
const costDialogVisible = ref(false)
const editingCostId = ref<number | null>(null)
const costForm = reactive<FlightCostSavePayload>({
  carrierCode: 'CK',
  flightNo: '221',
  flightDate: new Date().toISOString().slice(0, 10),
  depAirportCode: 'PVG',
  actype: 'B77F',
  quotaFlightChargeT1: '18.0000',
  chargeSubtotal: '128.4500',
  varCostSubtotal: '42.0000',
  profitSubtotal: '86.4500',
})

function formatTicket7(val: number): string {
  return String(val).padStart(7, '0')
}

async function loadRanges() {
  const res = await pageAwbStockRanges({
    pageNum: rangeQuery.pageNum,
    pageSize: rangeQuery.pageSize,
    agentSixCode: rangeQuery.agentSixCode.trim() || undefined,
    di: rangeQuery.di || undefined,
  })
  ranges.value = res.data.data.records
  rangeTotal.value = res.data.data.total
}

async function loadCosts() {
  const res = await pageFlightCosts({
    pageNum: costQuery.pageNum,
    pageSize: costQuery.pageSize,
    carrierCode: costQuery.carrierCode.trim() || undefined,
    flightNo: costQuery.flightNo.trim() || undefined,
  })
  costs.value = res.data.data.records
  costTotal.value = res.data.data.total
}

async function loadAll() {
  loading.value = true
  try {
    await Promise.all([loadRanges(), loadCosts()])
  } finally {
    loading.value = false
  }
}

async function runValidateAwb() {
  if (!isValidAwbMod7(checkForm.awbNo)) {
    ElMessage.warning(t('cargo.common.mod7Invalid'))
    return
  }
  const res = await validateAwbStock({
    awbPrefix: checkForm.awbPrefix.trim(),
    awbNo: checkForm.awbNo.trim(),
    agentSixCode: checkForm.agentSixCode.trim(),
    di: checkForm.di,
  })
  if (res.data.data.valid) {
    ElMessage.success(t('cargo.common.operationSuccess'))
  } else {
    ElMessage.error(res.data.data.message || t('cargo.common.mod7Invalid'))
  }
}

function openCreateRange() {
  editingRangeId.value = null
  Object.assign(rangeForm, {
    awbPrefix: '112',
    ticketFrom: 2000000,
    ticketTo: 2000999,
    agentSixCode: 'AGT001',
    iataCode: '',
    di: 'I',
    status: 'ACTIVE',
  })
  rangeDialogVisible.value = true
}

function openEditRange(row: PrcAwbStockRangeVO) {
  editingRangeId.value = row.id
  Object.assign(rangeForm, {
    awbPrefix: row.awbPrefix,
    ticketFrom: row.ticketFrom,
    ticketTo: row.ticketTo,
    agentSixCode: row.agentSixCode,
    iataCode: row.iataCode ?? '',
    di: row.di,
    status: row.status,
  })
  rangeDialogVisible.value = true
}

async function submitRange() {
  saving.value = true
  try {
    const payload: AwbStockRangeSavePayload = {
      awbPrefix: rangeForm.awbPrefix.trim(),
      ticketFrom: Number(rangeForm.ticketFrom),
      ticketTo: Number(rangeForm.ticketTo),
      agentSixCode: rangeForm.agentSixCode.trim().toUpperCase(),
      iataCode: rangeForm.iataCode?.trim() || undefined,
      di: rangeForm.di,
      status: rangeForm.status,
    }
    if (editingRangeId.value) {
      await updateAwbStockRange(editingRangeId.value, payload)
    } else {
      await createAwbStockRange(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    rangeDialogVisible.value = false
    await loadRanges()
  } finally {
    saving.value = false
  }
}

async function handleDeleteRange(row: PrcAwbStockRangeVO) {
  const label = `${row.awbPrefix}-${formatTicket7(row.ticketFrom)}~${formatTicket7(row.ticketTo)}`
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: label }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteAwbStockRange(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadRanges()
}

function openCreateCost() {
  editingCostId.value = null
  Object.assign(costForm, {
    carrierCode: 'CK',
    flightNo: '221',
    flightDate: new Date().toISOString().slice(0, 10),
    depAirportCode: 'PVG',
    actype: 'B77F',
    quotaFlightChargeT1: '18.0000',
    chargeSubtotal: '128.4500',
    varCostSubtotal: '42.0000',
    profitSubtotal: '86.4500',
  })
  costDialogVisible.value = true
}

function openEditCost(row: PrcFlightCostVO) {
  editingCostId.value = row.id
  Object.assign(costForm, {
    carrierCode: row.carrierCode,
    flightNo: row.flightNo,
    flightDate: row.flightDate,
    depAirportCode: row.depAirportCode,
    actype: row.actype ?? '',
    quotaFlightChargeT1: row.quotaFlightChargeT1,
    chargeSubtotal: row.chargeSubtotal,
    varCostSubtotal: row.varCostSubtotal,
    profitSubtotal: row.profitSubtotal,
  })
  costDialogVisible.value = true
}

async function submitCost() {
  saving.value = true
  try {
    const payload: FlightCostSavePayload = {
      carrierCode: costForm.carrierCode.trim().toUpperCase(),
      flightNo: costForm.flightNo.trim(),
      flightDate: costForm.flightDate,
      depAirportCode: costForm.depAirportCode.trim().toUpperCase(),
      actype: costForm.actype?.trim().toUpperCase() || undefined,
      quotaFlightChargeT1: costForm.quotaFlightChargeT1?.trim() || '0.0000',
      chargeSubtotal: costForm.chargeSubtotal.trim(),
      varCostSubtotal: costForm.varCostSubtotal?.trim() || '0.0000',
      profitSubtotal: costForm.profitSubtotal?.trim() || '0.0000',
    }
    if (editingCostId.value) {
      await updateFlightCost(editingCostId.value, payload)
    } else {
      await createFlightCost(payload)
    }
    ElMessage.success(t('cargo.common.saveSuccess'))
    costDialogVisible.value = false
    await loadCosts()
  } finally {
    saving.value = false
  }
}

async function handleDeleteCost(row: PrcFlightCostVO) {
  const label = `${row.carrierCode}${row.flightNo}/${row.flightDate}`
  await ElMessageBox.confirm(
    t('cargo.pricing.deleteConfirm', { code: label }),
    t('cargo.common.delete'),
    { type: 'warning' },
  )
  await deleteFlightCost(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadCosts()
}

function handleSearchCosts() {
  costQuery.pageNum = 1
  void loadCosts()
}

function handleResetCosts() {
  costQuery.carrierCode = ''
  costQuery.flightNo = ''
  costQuery.pageNum = 1
  void loadCosts()
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.awbStockTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.awbStockDesc') }}</p>
      </div>
      <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.pricing.tabAwbStock')" name="awb">
          <div class="cargo-toolbar">
            <el-form :inline="true" :model="checkForm" class="cargo-filter-bar">
              <el-form-item :label="t('cargo.common.awbNo')">
                <AwbThreePartInput
                  v-model:awb-prefix="checkForm.awbPrefix"
                  v-model:awb-no="checkForm.awbNo"
                />
              </el-form-item>
              <el-form-item :label="t('cargo.common.accAgentCode')">
                <el-input v-model="checkForm.agentSixCode" style="width: 115px" />
              </el-form-item>
              <el-form-item :label="t('cargo.common.di')">
                <el-select v-model="checkForm.di" style="width: 105px">
                  <el-option :label="t('cargo.common.international')" value="I" />
                  <el-option :label="t('cargo.common.domestic')" value="D" />
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" @click="runValidateAwb">
                  {{ t('cargo.pricing.validateAwb') }}
                </el-button>
              </el-form-item>
            </el-form>
            <el-button v-permission="'pricing:awb:write'" type="primary" @click="openCreateRange">
              {{ t('cargo.pricing.createAwbRange') }}
            </el-button>
          </div>

          <el-table :data="ranges" stripe border>
            <el-table-column :label="t('cargo.common.awbPrefix')" prop="awbPrefix" width="100" />
            <el-table-column :label="t('cargo.pricing.startAwb')" width="130">
              <template #default="{ row }">{{ formatTicket7(row.ticketFrom) }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.pricing.endAwb')" width="130">
              <template #default="{ row }">{{ formatTicket7(row.ticketTo) }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.accAgentCode')" prop="agentSixCode" width="120" />
            <el-table-column :label="t('cargo.pricing.iataCode')" prop="iataCode" width="110">
              <template #default="{ row }">{{ row.iataCode || '-' }}</template>
            </el-table-column>
            <el-table-column :label="t('cargo.common.di')" prop="di" width="85" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'pricing:awb:write'" link type="primary" @click="openEditRange(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button v-permission="'pricing:awb:write'" link type="danger" @click="handleDeleteRange(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="cargo-pagination">
            <el-pagination
              v-model:current-page="rangeQuery.pageNum"
              v-model:page-size="rangeQuery.pageSize"
              :total="rangeTotal"
              :page-sizes="[10, 20, 50, 100]"
              layout="total, sizes, prev, pager, next"
              @current-change="loadRanges"
              @size-change="loadRanges"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.pricing.tabFlightCost')" name="cost">
          <div class="cargo-toolbar">
            <el-form :inline="true" :model="costQuery" class="cargo-filter-bar">
              <el-form-item :label="t('cargo.common.carrier')">
                <el-input v-model="costQuery.carrierCode" clearable style="width: 90px" />
              </el-form-item>
              <el-form-item :label="t('cargo.common.flightNo')">
                <el-input v-model="costQuery.flightNo" clearable style="width: 110px" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" @click="handleSearchCosts">{{ t('cargo.common.search') }}</el-button>
                <el-button @click="handleResetCosts">{{ t('cargo.common.reset') }}</el-button>
              </el-form-item>
            </el-form>
            <el-button v-permission="'pricing:awb:write'" type="primary" @click="openCreateCost">
              {{ t('cargo.pricing.createFlightCost') }}
            </el-button>
          </div>

          <el-table :data="costs" stripe border>
            <el-table-column :label="t('cargo.common.carrier')" prop="carrierCode" width="85" />
            <el-table-column :label="t('cargo.common.flightNo')" prop="flightNo" width="95" />
            <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.actype')" prop="actype" width="90" />
            <el-table-column :label="t('cargo.pricing.varCostSubtotal')" prop="varCostSubtotal" width="130" />
            <el-table-column
              :label="t('cargo.pricing.chargeSubtotalDisplay')"
              prop="chargeSubtotalDisplay"
              width="145"
            />
            <el-table-column :label="t('cargo.pricing.profitSubtotal')" prop="profitSubtotal" width="125" />
            <el-table-column :label="t('cargo.common.actions')" width="135" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'pricing:awb:write'" link type="primary" @click="openEditCost(row)">
                  {{ t('cargo.common.edit') }}
                </el-button>
                <el-button v-permission="'pricing:awb:write'" link type="danger" @click="handleDeleteCost(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="cargo-pagination">
            <el-pagination
              v-model:current-page="costQuery.pageNum"
              v-model:page-size="costQuery.pageSize"
              :total="costTotal"
              :page-sizes="[10, 20, 50, 100]"
              layout="total, sizes, prev, pager, next"
              @current-change="loadCosts"
              @size-change="handleSearchCosts"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 112 号段弹窗 -->
    <el-dialog
      v-model="rangeDialogVisible"
      :title="editingRangeId ? t('cargo.pricing.editAwbRange') : t('cargo.pricing.createAwbRange')"
      width="540px"
    >
      <el-form :model="rangeForm" label-width="125px">
        <el-form-item :label="t('cargo.common.awbPrefix')">
          <el-input v-model="rangeForm.awbPrefix" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.startAwb')">
          <el-input-number v-model="rangeForm.ticketFrom" :min="0" :max="9999999" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.endAwb')">
          <el-input-number v-model="rangeForm.ticketTo" :min="0" :max="9999999" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.accAgentCode')">
          <el-input v-model="rangeForm.agentSixCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.iataCode')">
          <el-input v-model="rangeForm.iataCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.di')">
          <el-select v-model="rangeForm.di" style="width: 100%">
            <el-option :label="t('cargo.common.international')" value="I" />
            <el-option :label="t('cargo.common.domestic')" value="D" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.common.status')">
          <el-select v-model="rangeForm.status" style="width: 100%">
            <el-option label="ACTIVE" value="ACTIVE" />
            <el-option label="FROZEN" value="FROZEN" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rangeDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitRange">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- 航班变动成本弹窗 -->
    <el-dialog
      v-model="costDialogVisible"
      :title="editingCostId ? t('cargo.pricing.editFlightCost') : t('cargo.pricing.createFlightCost')"
      width="600px"
    >
      <el-form :model="costForm" label-width="125px" class="cargo-dialog-grid">
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="costForm.carrierCode" maxlength="2" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="costForm.flightNo" maxlength="5" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker
            v-model="costForm.flightDate"
            type="date"
            :value-format="CARGO_DATE_FORMAT"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')">
          <el-input v-model="costForm.depAirportCode" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.actype')">
          <el-input v-model="costForm.actype" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.quotaFlightChargeT1')">
          <el-input v-model="costForm.quotaFlightChargeT1" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.chargeSubtotal')">
          <el-input v-model="costForm.chargeSubtotal" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.varCostSubtotal')">
          <el-input v-model="costForm.varCostSubtotal" />
        </el-form-item>
        <el-form-item :label="t('cargo.pricing.profitSubtotal')">
          <el-input v-model="costForm.profitSubtotal" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="costDialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" :loading="saving" @click="submitCost">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.cargo-filter-bar {
  margin-bottom: 0;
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
