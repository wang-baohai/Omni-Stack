<script setup lang="ts">
/** CBA 装机计划、预配载仿真与 IATA FBL 报文发布页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  exportCbaCsv,
  exportCbaPdf,
  pageCbaHistory,
  previewCbaPlan,
  publishCbaPlan,
  resendCbaFbl,
  type CbaPreviewVO,
  type CbaPublishVO,
} from '@/api/booking-cba'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const preview = ref<CbaPreviewVO | null>(null)
const history = ref<CbaPublishVO[]>([])
const fblDialog = ref(false)
const currentFblText = ref('')

const query = reactive({
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  airportCode: 'PVG',
  cbaType: 'INT',
})

async function loadPreview() {
  loading.value = true
  try {
    const [p, h] = await Promise.all([
      previewCbaPlan({ ...query }),
      pageCbaHistory({ pageNum: 1, pageSize: 20, carrierCode: query.carrierCode, flightNo: query.flightNo }),
    ])
    preview.value = p.data.data
    history.value = h.data.data.records
  } finally {
    loading.value = false
  }
}

async function handlePublish() {
  const res = await publishCbaPlan({ ...query })
  currentFblText.value = res.data.data.fblText || ''
  fblDialog.value = true
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadPreview()
}

async function handleResend(row: CbaPublishVO) {
  const res = await resendCbaFbl(row.id)
  currentFblText.value = res.data.data.fblText
  fblDialog.value = true
  ElMessage.success(t('cargo.common.operationSuccess'))
}

async function handleExportCbaPdf(row: CbaPublishVO) {
  const res = await exportCbaPdf(row.id)
  const url = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = url
  a.download = `cba-${row.carrierCode}${row.flightNo}-v${row.publishCount}.pdf`
  a.click()
  URL.revokeObjectURL(url)
}

async function handleExportCbaCsv(row: CbaPublishVO) {
  const res = await exportCbaCsv(row.id)
  const url = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = url
  a.download = `cba-${row.carrierCode}${row.flightNo}-v${row.publishCount}.csv`
  a.click()
  URL.revokeObjectURL(url)
}

onMounted(() => {
  void loadPreview()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.cbaTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.cbaDesc') }}</p>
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
          <el-input v-model="query.airportCode" style="width: 80px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadPreview">{{ t('cargo.booking.previewCba') }}</el-button>
          <el-button v-permission="'booking:cba:publish'" type="success" @click="handlePublish">
            {{ t('cargo.booking.publishCba') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-alert
        v-if="preview"
        :type="preview.preloadingStatus.overloadWarning ? 'error' : 'success'"
        :title="`${t('cargo.booking.loadRate')}: ${preview.preloadingStatus.loadRatePct}% · ${t('cargo.booking.volumeRate')}: ${preview.preloadingStatus.volumeRatePct}% — ${preview.preloadingStatus.uldBalanceAdvice}`"
        show-icon
        :closable="false"
        class="cargo-alert"
      />

      <el-table v-if="preview" :data="preview.items" stripe border>
        <el-table-column :label="t('cargo.common.awbNo')" width="150">
          <template #default="{ row }">
            {{ row.awbNo ? `${row.awbPrefix}-${row.awbNo}` : '-' }}
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.origin')" prop="origin" width="85" />
        <el-table-column :label="t('cargo.common.dest')" prop="dest" width="85" />
        <el-table-column :label="t('cargo.common.pieces')" prop="cfmPieces" width="85" />
        <el-table-column :label="t('cargo.common.weight')" prop="cfmWeight" width="110" />
        <el-table-column :label="t('cargo.common.volume')" prop="cfmVolume" width="105" />
        <el-table-column :label="t('cargo.common.cargoDesc')" prop="cargoDesc" min-width="180" />
        <el-table-column :label="t('cargo.common.status')" prop="sourceType" width="110" />
      </el-table>

      <el-table :data="history" size="small" border class="cargo-history-table">
        <el-table-column :label="t('cargo.booking.publishVersion')" prop="publishCount" width="95" />
        <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
        <el-table-column :label="t('cargo.common.pieces')" prop="totalPcs" width="85" />
        <el-table-column :label="t('cargo.common.weight')" prop="totalWeight" width="110" />
        <el-table-column :label="t('cargo.booking.loadRate')" prop="loadRatePct" width="100" />
        <el-table-column :label="t('cargo.common.actions')" width="260">
          <template #default="{ row }">
            <el-button
              v-permission="'booking:cba:send-fbl'"
              link
              type="primary"
              @click="handleResend(row)"
            >
              {{ t('cargo.booking.resendFbl') }}
            </el-button>
            <el-button link type="success" @click="handleExportCbaPdf(row)">PDF</el-button>
            <el-button link type="info" @click="handleExportCbaCsv(row)">CSV</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="fblDialog" :title="t('cargo.booking.fblPreview')" width="620px">
      <pre class="cargo-fbl-box">{{ currentFblText }}</pre>
      <template #footer>
        <el-button type="primary" @click="fblDialog = false">{{ t('cargo.common.confirm') }}</el-button>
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
.cargo-alert {
  margin-bottom: 12px;
}
.cargo-history-table {
  margin-top: 16px;
}
.cargo-fbl-box {
  margin: 0;
  padding: 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  font-family: monospace;
  white-space: pre-wrap;
}
</style>
