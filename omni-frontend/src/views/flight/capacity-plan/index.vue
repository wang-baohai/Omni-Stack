<script setup lang="ts">
/** 周/月运力编排甘特工作台：支持机队维护、5 模式自动排班、甘特航班条可视化、一键发布动态与三文件 ZIP 导出。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createCapacityAircraft,
  exportCapacityPlanZip,
  listCapacityAircrafts,
  listCapacityPlanFlights,
  pageCapacityPlans,
  publishCapacityPlan,
  runAutoCapacitySchedule,
  saveCapacityPlanDraft,
  type CapacityAircraftVO,
  type CapacityPlanVO,
  type GanttFlightItem,
} from '@/api/flight-capacity'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const aircrafts = ref<CapacityAircraftVO[]>([])
const plans = ref<CapacityPlanVO[]>([])
const selectedPlan = ref<CapacityPlanVO | null>(null)
const ganttFlights = ref<GanttFlightItem[]>([])

const scheduleDialog = ref(false)
const scheduleForm = reactive({
  planName: 'Weekly Capacity Plan',
  planType: 'WEEKLY' as 'WEEKLY' | 'MONTHLY',
  scheduleMode: 'WEEKLY_PREDICT' as 'BASIC_GREEDY' | 'YEAR_TARGET' | 'ROUTE_PRIORITY' | 'WEEKLY_PREDICT' | 'MONTHLY_ROLLING',
  flightSession: 'S26',
  startDate: new Date().toISOString().slice(0, 10),
  endDate: new Date(Date.now() + 6 * 86400000).toISOString().slice(0, 10),
  predictVirtualAircraftNum: 1,
})

const aircraftDialog = ref(false)
const aircraftForm = reactive({
  acNo: 'B-2076',
  acType: 'B77F',
  planPriority: 1,
  maxDayHours: 18,
  defaultAirport: 'PVG',
})

const ganttRows = computed(() => {
  const map = new Map<string, GanttFlightItem[]>()
  for (const f of ganttFlights.value) {
    const key = f.acNo || 'VIRTUAL'
    const list = map.get(key) || []
    list.push(f)
    map.set(key, list)
  }
  return Array.from(map.entries()).map(([acNo, flights]) => ({ acNo, flights }))
})

async function loadAll() {
  loading.value = true
  try {
    const [aRes, pRes] = await Promise.all([
      listCapacityAircrafts(),
      pageCapacityPlans({ pageNum: 1, pageSize: 30 }),
    ])
    aircrafts.value = aRes.data.data
    plans.value = pRes.data.data.records
    if (plans.value.length && !selectedPlan.value) {
      await selectPlan(plans.value[0])
    }
  } finally {
    loading.value = false
  }
}

async function selectPlan(plan: CapacityPlanVO) {
  selectedPlan.value = plan
  const res = await listCapacityPlanFlights(plan.id)
  ganttFlights.value = res.data.data
}

async function submitSchedule() {
  const res = await runAutoCapacitySchedule({
    flightSession: scheduleForm.flightSession,
    planType: scheduleForm.planType,
    scheduleMode: scheduleForm.scheduleMode,
    startDate: scheduleForm.startDate,
    endDate: scheduleForm.endDate,
    predictVirtualAircraftNum: scheduleForm.predictVirtualAircraftNum,
  })
  const flights = res.data.data.aircraftRows.flatMap((r) => r.flights)
  ganttFlights.value = flights
  if (flights.length > 0) {
    const saved = await saveCapacityPlanDraft({
      planName: scheduleForm.planName,
      planType: scheduleForm.planType,
      planSeason: scheduleForm.flightSession,
      scheduleMode: scheduleForm.scheduleMode,
      planStartDate: scheduleForm.startDate,
      planEndDate: scheduleForm.endDate,
      totalFlight: flights.length,
      flights,
    })
    selectedPlan.value = saved.data.data
  }
  scheduleDialog.value = false
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadAll()
}

async function submitAircraft() {
  await createCapacityAircraft({ ...aircraftForm })
  aircraftDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function handlePublish(plan: CapacityPlanVO) {
  const res = await publishCapacityPlan(plan.id)
  ElMessage.success(t('cargo.flight.publishedCount', { count: res.data.data.totalPublishedFlights }))
  await loadAll()
}

async function handleExport(plan: CapacityPlanVO) {
  const res = await exportCapacityPlanZip(plan.id)
  const url = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = url
  a.download = `${plan.planNo || plan.id}.zip`
  a.click()
  URL.revokeObjectURL(url)
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.flight.capacityPlanTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.capacityPlanDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'flight:capacity:plan'" type="primary" @click="scheduleDialog = true">
          {{ t('cargo.flight.runAutoSchedule') }}
        </el-button>
        <el-button v-permission="'flight:capacity:plan'" @click="aircraftDialog = true">
          {{ t('cargo.flight.addAircraft') }}
        </el-button>
        <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-table :data="plans" stripe border highlight-current-row @row-click="selectPlan">
        <el-table-column :label="t('cargo.flight.planNo')" prop="planNo" width="150" />
        <el-table-column :label="t('cargo.flight.planName')" prop="planName" min-width="170" />
        <el-table-column :label="t('cargo.flight.scheduleMode')" prop="scheduleMode" width="155" />
        <el-table-column :label="t('cargo.common.startDate')" prop="planStartDate" width="115" />
        <el-table-column :label="t('cargo.common.endDate')" prop="planEndDate" width="115" />
        <el-table-column :label="t('cargo.common.status')" prop="status" width="105" />
        <el-table-column :label="t('cargo.common.actions')" width="210">
          <template #default="{ row }">
            <el-button v-permission="'flight:capacity:publish'" link type="success" @click.stop="handlePublish(row)">
              {{ t('cargo.flight.publishPlan') }}
            </el-button>
            <el-button v-permission="'flight:capacity:export'" link type="primary" @click.stop="handleExport(row)">
              {{ t('cargo.flight.exportZip') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card v-if="selectedPlan || ganttRows.length" shadow="never">
      <template #header>
        <strong>{{ t('cargo.flight.ganttBoard') }} — {{ selectedPlan?.planName || scheduleForm.planName }}</strong>
      </template>
      <div v-if="!ganttRows.length" class="cargo-empty">{{ t('cargo.flight.noGanttFlights') }}</div>
      <div v-else class="gantt-grid">
        <div v-for="row in ganttRows" :key="row.acNo" class="gantt-row">
          <div class="gantt-aircraft">{{ row.acNo }}</div>
          <div class="gantt-bars">
            <div
              v-for="(flt, idx) in row.flights"
              :key="flt.id || idx"
              class="gantt-pill"
              :class="{ 'is-virtual': flt.predict }"
            >
              <strong>{{ flt.carrierCode }}{{ flt.flightNo }}</strong>
              <span>{{ flt.depAirportCode }}→{{ flt.arrAirportCode }}</span>
              <small>{{ flt.flightDate }}</small>
            </div>
          </div>
        </div>
      </div>
    </el-card>

    <el-dialog v-model="scheduleDialog" :title="t('cargo.flight.runAutoSchedule')" width="520px">
      <el-form :model="scheduleForm" label-width="125px">
        <el-form-item :label="t('cargo.flight.planName')"><el-input v-model="scheduleForm.planName" /></el-form-item>
        <el-form-item :label="t('cargo.flight.planType')">
          <el-select v-model="scheduleForm.planType">
            <el-option label="WEEKLY" value="WEEKLY" />
            <el-option label="MONTHLY" value="MONTHLY" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.flight.scheduleMode')">
          <el-select v-model="scheduleForm.scheduleMode" style="width: 100%">
            <el-option label="BASIC_GREEDY" value="BASIC_GREEDY" />
            <el-option label="YEAR_TARGET" value="YEAR_TARGET" />
            <el-option label="ROUTE_PRIORITY" value="ROUTE_PRIORITY" />
            <el-option label="WEEKLY_PREDICT" value="WEEKLY_PREDICT" />
            <el-option label="MONTHLY_ROLLING" value="MONTHLY_ROLLING" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.flight.seasonCode')"><el-input v-model="scheduleForm.flightSession" /></el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker v-model="scheduleForm.startDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.endDate')">
          <el-date-picker v-model="scheduleForm.endDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="scheduleDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitSchedule">{{ t('cargo.common.submit') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="aircraftDialog" :title="t('cargo.flight.addAircraft')" width="420px">
      <el-form :model="aircraftForm" label-width="110px">
        <el-form-item :label="t('cargo.flight.regNo')"><el-input v-model="aircraftForm.acNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.actype')"><el-input v-model="aircraftForm.acType" /></el-form-item>
        <el-form-item :label="t('cargo.flight.airportCode')"><el-input v-model="aircraftForm.defaultAirport" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="aircraftDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitAircraft">{{ t('cargo.common.save') }}</el-button>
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
.gantt-grid {
  display: grid;
  gap: 10px;
}
.gantt-row {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 12px;
  align-items: center;
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}
.gantt-aircraft {
  font-weight: 600;
}
.gantt-bars {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.gantt-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 4px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-5);
  font-size: 12px;
}
.gantt-pill.is-virtual {
  background: var(--el-color-warning-light-9);
  border-color: var(--el-color-warning-light-5);
}
.cargo-empty {
  color: var(--el-text-color-secondary);
  padding: 16px 0;
}
</style>
