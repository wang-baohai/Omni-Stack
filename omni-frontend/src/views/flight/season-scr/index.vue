<script setup lang="ts">
/** IATA 航季自动生成、SCR-SSIM 报文解析/预览与双轨版本管理页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  autoGenerateSeasons,
  confirmScrVersion,
  listScrRecords,
  listScrVersions,
  listSeasons,
  parseScrText,
  previewScrMessage,
  type ScrVersionVO,
  type SeasonScrVO,
  type SeasonVO,
} from '@/api/flight-capacity'

const { t } = useI18n()
const loading = ref(false)
const activeTab = ref('scr')
const seasons = ref<SeasonVO[]>([])
const scrList = ref<SeasonScrVO[]>([])
const versions = ref<ScrVersionVO[]>([])

const filter = reactive({
  flightSession: 'S26',
  scrType: 'SAL',
  scrAirport: 'FRA',
  isVersion: 'N',
})

const parseDialog = ref(false)
const parseForm = reactive({
  scrType: 'SAL',
  rawMessage: 'SCR\nS26\n29MAR\nFRA\nNCK223 29MAR24OCT 1030500 00077F PVG0130 F\nSI CARGO SCR',
  saveToDb: true,
})

const previewDialog = ref(false)
const previewText = ref('')

async function loadAll() {
  loading.value = true
  try {
    const [sRes, rRes, vRes] = await Promise.all([
      listSeasons(),
      listScrRecords({
        flightSession: filter.flightSession || undefined,
        scrType: filter.scrType || undefined,
        isVersion: filter.isVersion,
      }),
      listScrVersions({ flightSession: filter.flightSession || undefined }),
    ])
    seasons.value = sRes.data.data
    scrList.value = rRes.data.data
    versions.value = vRes.data.data
  } finally {
    loading.value = false
  }
}

async function handleAutoGenSeasons() {
  await autoGenerateSeasons(2)
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadAll()
}

async function submitParse() {
  await parseScrText({ ...parseForm })
  parseDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function handlePreviewScr() {
  const res = await previewScrMessage({
    flightSession: filter.flightSession || 'S26',
    scrType: filter.scrType || 'SAL',
    scrAirport: filter.scrAirport || 'FRA',
  })
  previewText.value = res.data.data
  previewDialog.value = true
}

async function handleConfirmVersion() {
  await confirmScrVersion({
    flightSession: filter.flightSession || 'S26',
    scrType: filter.scrType || 'SAL',
    scrAirport: filter.scrAirport || 'FRA',
  })
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadAll()
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.flight.seasonScrTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.seasonScrDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'flight:airport:write'" type="primary" @click="handleAutoGenSeasons">
          {{ t('cargo.flight.autoGenSeasons') }}
        </el-button>
        <el-button v-permission="'flight:airport:write'" type="success" @click="parseDialog = true">
          {{ t('cargo.flight.parseScr') }}
        </el-button>
        <el-button @click="handlePreviewScr">{{ t('cargo.flight.previewScr') }}</el-button>
        <el-button v-permission="'flight:airport:write'" type="warning" @click="handleConfirmVersion">
          {{ t('cargo.flight.confirmScrVersion') }}
        </el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="filter" class="cargo-toolbar">
        <el-form-item :label="t('cargo.flight.seasonCode')">
          <el-input v-model="filter.flightSession" style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.flight.scrStage')">
          <el-select v-model="filter.scrType" style="width: 100px">
            <el-option label="SAL" value="SAL" />
            <el-option label="SRD" value="SRD" />
            <el-option label="HDB" value="HDB" />
            <el-option label="SHL" value="SHL" />
            <el-option label="KPL" value="KPL" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.flight.airportCode')">
          <el-input v-model="filter.scrAirport" style="width: 85px" />
        </el-form-item>
        <el-form-item :label="t('cargo.flight.trackMode')">
          <el-select v-model="filter.isVersion" style="width: 150px">
            <el-option :label="t('cargo.flight.trackWorking')" value="N" />
            <el-option :label="t('cargo.flight.trackVersion')" value="Y" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadAll">{{ t('cargo.common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.flight.tabScrRecords')" name="scr">
          <el-table :data="scrList" stripe border>
            <el-table-column :label="t('cargo.flight.seasonCode')" prop="flightSession" width="90" />
            <el-table-column :label="t('cargo.flight.scrStage')" prop="scrType" width="85" />
            <el-table-column :label="t('cargo.flight.airportCode')" prop="scrAirport" width="85" />
            <el-table-column :label="t('cargo.common.flightNo')" prop="firstFltNo" width="100" />
            <el-table-column :label="t('cargo.common.actype')" prop="fltAcType" width="85" />
            <el-table-column :label="t('cargo.flight.weekDay')" prop="fltWeekUtc" width="105" />
            <el-table-column :label="t('cargo.common.startDate')" prop="startDate" width="115" />
            <el-table-column :label="t('cargo.common.endDate')" prop="endDate" width="115" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.flight.tabSeasons')" name="seasons">
          <el-table :data="seasons" stripe border>
            <el-table-column :label="t('cargo.flight.seasonCode')" prop="flightSession" width="110" />
            <el-table-column :label="t('cargo.common.startDate')" prop="startDate" width="125" />
            <el-table-column :label="t('cargo.common.endDate')" prop="endDate" width="125" />
            <el-table-column :label="t('cargo.common.remark')" prop="remarks" min-width="160" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.flight.tabScrVersions')" name="versions">
          <el-table :data="versions" stripe border>
            <el-table-column :label="t('cargo.flight.seasonCode')" prop="flightSession" width="100" />
            <el-table-column :label="t('cargo.flight.versionNo')" prop="versionNo" width="150" />
            <el-table-column :label="t('cargo.flight.scrStage')" prop="scrType" width="95" />
            <el-table-column :label="t('cargo.flight.airportCode')" prop="scrAirport" width="95" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="parseDialog" :title="t('cargo.flight.parseScr')" width="620px">
      <el-form :model="parseForm" label-width="110px">
        <el-form-item :label="t('cargo.flight.scrStage')"><el-input v-model="parseForm.scrType" /></el-form-item>
        <el-form-item :label="t('cargo.flight.scrRawText')">
          <el-input v-model="parseForm.rawMessage" type="textarea" :rows="7" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="parseDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitParse">{{ t('cargo.common.submit') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="previewDialog" :title="t('cargo.flight.previewScr')" width="620px">
      <pre class="cargo-code-box">{{ previewText }}</pre>
      <template #footer>
        <el-button type="primary" @click="previewDialog = false">{{ t('cargo.common.confirm') }}</el-button>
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
  flex-wrap: wrap;
}
.cargo-toolbar {
  margin-bottom: 12px;
}
.cargo-code-box {
  margin: 0;
  padding: 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  font-family: monospace;
  white-space: pre-wrap;
}
</style>
