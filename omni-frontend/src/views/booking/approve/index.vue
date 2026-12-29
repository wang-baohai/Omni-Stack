<script setup lang="ts">
/** 吨控批舱作业台：5 块聚合看板 + 容忍批量批复(SS/UU) + 批量改备注 + 航班转订。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  approveSegmentsBatch,
  exportBlnDiffCsv,
  getApproveFivePanel,
  getApproveFlightQuota,
  listApproveFlightSegments,
  preCheckRfsAttachments,
  transferFlights,
  type ApproveFivePanelVO,
  type ApproveFlightQuotaSummaryVO,
  type ApproveItemResultVO,
} from '@/api/booking-approve'
import type { SegmentVO } from '@/api/booking-reservation'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()

const loading = ref(false)
const board = ref<ApproveFlightQuotaSummaryVO | null>(null)
const fivePanel = ref<ApproveFivePanelVO | null>(null)
const segments = ref<SegmentVO[]>([])
const selected = ref<SegmentVO[]>([])
const lastResults = ref<ApproveItemResultVO[]>([])

const query = reactive({
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  depAirportCode: 'PVG',
  arrAirportCode: 'LAX',
  blnUldText: '1(AKE)',
})

const transferDialog = ref(false)
const transferForm = reactive({
  targetCarrierCode: 'MU',
  targetFlightNo: '587',
  targetFlightDate: new Date().toISOString().slice(0, 10),
  targetDepAirportCode: 'PVG',
  targetArrAirportCode: 'LAX',
  reason: '',
})

async function loadFlightBoard() {
  loading.value = true
  try {
    const [qRes, sRes, fpRes] = await Promise.all([
      getApproveFlightQuota({
        carrierCode: query.carrierCode,
        flightNo: query.flightNo,
        flightDate: query.flightDate,
        depAirportCode: query.depAirportCode,
        arrAirportCode: query.arrAirportCode,
      }),
      listApproveFlightSegments({
        carrierCode: query.carrierCode,
        flightNo: query.flightNo,
        flightDate: query.flightDate,
        depAirportCode: query.depAirportCode,
        arrAirportCode: query.arrAirportCode,
      }),
      getApproveFivePanel({
        carrierCode: query.carrierCode,
        flightNo: query.flightNo,
        flightDate: query.flightDate,
        depAirportCode: query.depAirportCode,
        arrAirportCode: query.arrAirportCode,
      }),
    ])
    board.value = qRes.data.data
    segments.value = sRes.data.data
    fivePanel.value = fpRes.data.data
  } finally {
    loading.value = false
  }
}

function handleSelection(val: SegmentVO[]) {
  selected.value = val
}

async function handleBatchApprove(targetStatus: 'SS' | 'UU') {
  if (!selected.value.length) return
  const blnUld = query.blnUldText.trim()
    ? query.blnUldText.split(',').map((s) => s.trim()).filter(Boolean)
    : undefined
  const res = await approveSegmentsBatch(
    selected.value.map((seg) => ({
      segmentId: seg.id,
      targetStatus,
      blnUld: targetStatus === 'SS' ? blnUld : undefined,
    })),
  )
  lastResults.value = res.data.data
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadFlightBoard()
}

async function handleExportBlnDiff() {
  const res = await exportBlnDiffCsv({
    carrierCode: query.carrierCode,
    flightNo: query.flightNo,
    flightDate: query.flightDate,
    depAirportCode: query.depAirportCode,
    arrAirportCode: query.arrAirportCode,
  })
  const url = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = url
  a.download = `bln-diff-${query.carrierCode}${query.flightNo}-${query.flightDate}.csv`
  a.click()
  URL.revokeObjectURL(url)
}

async function handlePreCheckRfs() {
  if (!selected.value.length) return
  const res = await preCheckRfsAttachments(selected.value.map((s) => s.id))
  if (res.data.data.allSatisfied) {
    ElMessage.success(t('cargo.common.operationSuccess'))
  } else {
    ElMessage.warning(res.data.data.missingSegmentIds.join(', '))
  }
}

async function submitTransfer() {
  if (!selected.value.length) return
  await transferFlights({
    segmentIds: selected.value.map((s) => s.id),
    ...transferForm,
  })
  transferDialog.value = false
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadFlightBoard()
}

onMounted(() => {
  void loadFlightBoard()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.approveTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.approveDesc') }}</p>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="query" class="cargo-filter-bar">
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="query.carrierCode" style="width: 75px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="query.flightNo" style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="query.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 145px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')">
          <el-input v-model="query.depAirportCode" style="width: 80px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')">
          <el-input v-model="query.arrAirportCode" style="width: 80px" />
        </el-form-item>
        <el-form-item :label="t('cargo.booking.blnUld')">
          <el-input v-model="query.blnUldText" style="width: 120px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadFlightBoard">{{ t('cargo.booking.loadFlightBoard') }}</el-button>
        </el-form-item>
      </el-form>

      <section v-if="board" class="cargo-kpi-grid">
        <div class="omni-bento-card cargo-kpi-card">
          <span class="cargo-kpi-label">{{ t('cargo.booking.remainingWeight') }}</span>
          <strong class="cargo-kpi-value omni-num">{{ board.remainingWeight }}</strong>
        </div>
        <div class="omni-bento-card cargo-kpi-card">
          <span class="cargo-kpi-label">{{ t('cargo.booking.remainingVolume') }}</span>
          <strong class="cargo-kpi-value omni-num">{{ board.remainingVolume }}</strong>
        </div>
        <div class="omni-bento-card cargo-kpi-card">
          <span class="cargo-kpi-label">{{ t('cargo.booking.slmCost') }}</span>
          <strong class="cargo-kpi-value omni-num">{{ board.slmCostDisplay }}</strong>
        </div>
        <div class="omni-bento-card cargo-kpi-card">
          <span class="cargo-kpi-label">{{ t('cargo.booking.pullGoodsFee') }}</span>
          <strong class="cargo-kpi-value omni-num">{{ board.pullGoodsFee }}</strong>
        </div>
        <div class="omni-bento-card cargo-kpi-card">
          <span class="cargo-kpi-label">{{ t('cargo.booking.marginContribution') }}</span>
          <strong class="cargo-kpi-value omni-num">{{ board.marginContribution }}</strong>
        </div>
      </section>

      <div v-if="fivePanel" class="cargo-ratio-bar">
        <el-tag type="info">{{ t('cargo.booking.payloadRatio') }}: {{ fivePanel.payloadRatio }}</el-tag>
        <el-tag type="success">{{ t('cargo.booking.ssRatio') }}: {{ fivePanel.ssRatio }}</el-tag>
        <el-tag type="warning">{{ t('cargo.booking.nnRatio') }}: {{ fivePanel.nnRatio }}</el-tag>
        <el-tag>{{ t('cargo.booking.remainRatio') }}: {{ fivePanel.remainRatio }}</el-tag>
        <el-tag type="primary">{{ t('cargo.booking.marginWan') }}: {{ fivePanel.marginWan }}</el-tag>
      </div>

      <div class="cargo-toolbar">
        <el-button v-permission="'booking:approve:confirm'" type="success" @click="handleBatchApprove('SS')">
          {{ t('cargo.booking.batchApproveSS') }}
        </el-button>
        <el-button v-permission="'booking:approve:reject'" type="danger" @click="handleBatchApprove('UU')">
          {{ t('cargo.booking.batchApproveUU') }}
        </el-button>
        <el-button v-permission="'booking:approve:transfer'" type="warning" @click="transferDialog = true">
          {{ t('cargo.booking.transferFlightBtn') }}
        </el-button>
        <el-button @click="handlePreCheckRfs">{{ t('cargo.booking.preCheckRfsBtn') }}</el-button>
        <el-button @click="handleExportBlnDiff">{{ t('cargo.booking.exportBlnDiff') }}</el-button>
      </div>

      <el-table :data="segments" stripe border @selection-change="handleSelection">
        <el-table-column type="selection" width="48" />
        <el-table-column :label="t('cargo.common.status')" prop="status" width="85" />
        <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="85" />
        <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="85" />
        <el-table-column :label="t('cargo.common.pieces')" prop="reqPieces" width="80" />
        <el-table-column :label="t('cargo.common.weight')" prop="reqWeight" width="110" />
        <el-table-column :label="t('cargo.common.volume')" prop="reqVolume" width="100" />
        <el-table-column :label="t('cargo.common.salesPolicy')" prop="salesPolicyCode" width="110" />
        <el-table-column :label="t('cargo.common.remark')" prop="segRemarks" min-width="150" />
      </el-table>

      <el-table v-if="lastResults.length" :data="lastResults" size="small" border class="cargo-result-table">
        <el-table-column label="ID" prop="segmentId" width="100" />
        <el-table-column :label="t('cargo.common.status')" prop="status" width="100" />
        <el-table-column :label="t('cargo.booking.skipReason')" prop="skipReason" min-width="260" />
      </el-table>
    </el-card>

    <el-dialog v-model="transferDialog" :title="t('cargo.booking.transferFlightBtn')" width="460px">
      <el-form :model="transferForm" label-width="110px">
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="transferForm.targetCarrierCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="transferForm.targetFlightNo" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="transferForm.targetFlightDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.remark')">
          <el-input v-model="transferForm.reason" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitTransfer">{{ t('cargo.common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-filter-bar {
  margin-bottom: 12px;
}
.cargo-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}
.cargo-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 12px 14px;
}
.cargo-kpi-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.cargo-kpi-value {
  font-size: 20px;
}
.cargo-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
.cargo-result-table {
  margin-top: 12px;
}
</style>
