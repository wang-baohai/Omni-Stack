<script setup lang="ts">
/** 机场、RFS 卡班航线与中转衔接规则配置页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createAirport,
  listRfsRoutes,
  listTransitRules,
  pageAirports,
  type FlightAirportVO,
  type FlightRfsRouteVO,
  type FlightTransitRuleVO,
} from '@/api/flight'

const { t } = useI18n()
const activeTab = ref('airports')
const loading = ref(false)

const airports = ref<FlightAirportVO[]>([])
const rfsRoutes = ref<FlightRfsRouteVO[]>([])
const transitRules = ref<FlightTransitRuleVO[]>([])

const airportDialog = ref(false)
const airportForm = reactive({
  airportCode: '',
  airportName: '',
  cityCode: '',
  countryCode: 'CN',
  di: 'D',
  measUnit: 'CM',
  status: 'ACTIVE',
})

/** 并发加载机场、RFS 航线与中转规则列表。 */
async function loadAll() {
  loading.value = true
  try {
    const [a, r, tr] = await Promise.all([
      pageAirports({ pageNum: 1, pageSize: 100 }),
      listRfsRoutes(),
      listTransitRules(),
    ])
    airports.value = a.data.data.records
    rfsRoutes.value = r.data.data
    transitRules.value = tr.data.data
  } finally {
    loading.value = false
  }
}

/** 提交新建机场。 */
async function submitAirport() {
  await createAirport({ ...airportForm })
  airportDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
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
        <h1 class="omni-page-header__title">{{ t('cargo.flight.airportRouteTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.airportRouteDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button
          v-permission="'flight:airport:write'"
          type="primary"
          @click="airportDialog = true"
        >
          {{ t('cargo.common.create') }}
        </el-button>
        <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.flight.tabAirports')" name="airports">
          <el-table :data="airports" stripe border>
            <el-table-column :label="t('cargo.flight.airportCode')" prop="airportCode" width="110" />
            <el-table-column :label="t('cargo.flight.airportName')" prop="airportName" min-width="180" />
            <el-table-column :label="t('cargo.flight.cityCode')" prop="cityCode" width="110" />
            <el-table-column :label="t('cargo.flight.countryCode')" prop="countryCode" width="110" />
            <el-table-column :label="t('cargo.common.di')" prop="di" width="100" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.flight.tabRfsRoutes')" name="rfs">
          <el-table :data="rfsRoutes" stripe border>
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="110" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="110" />
            <el-table-column :label="t('cargo.flight.transHours')" prop="transHours" width="130" />
            <el-table-column :label="t('cargo.common.startDate')" prop="effectiveDate" width="130" />
            <el-table-column :label="t('cargo.common.endDate')" prop="expireDate" width="130" />
            <el-table-column :label="t('cargo.flight.requireAttachment')" prop="requireAttachment" width="150" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.flight.tabTransitRules')" name="transit">
          <el-table :data="transitRules" stripe border>
            <el-table-column :label="t('cargo.flight.airportCode')" prop="airportCode" width="110" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="fromDi" width="110" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="toDi" width="110" />
            <el-table-column :label="t('cargo.flight.minConnectMinutes')" prop="minConnectMinutes" width="160" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="airportDialog" :title="t('cargo.common.create')" width="460px">
      <el-form :model="airportForm" label-width="110px">
        <el-form-item :label="t('cargo.flight.airportCode')">
          <el-input v-model="airportForm.airportCode" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.flight.airportName')">
          <el-input v-model="airportForm.airportName" />
        </el-form-item>
        <el-form-item :label="t('cargo.flight.cityCode')">
          <el-input v-model="airportForm.cityCode" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.flight.countryCode')">
          <el-input v-model="airportForm.countryCode" maxlength="2" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.di')">
          <el-select v-model="airportForm.di" style="width: 100%">
            <el-option :label="t('cargo.common.international')" value="I" />
            <el-option :label="t('cargo.common.domestic')" value="D" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="airportDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitAirport">{{ t('cargo.common.save') }}</el-button>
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
</style>
