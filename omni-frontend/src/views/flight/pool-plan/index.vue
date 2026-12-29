<script setup lang="ts">
/** 闭环航线库与航季运力池维护及日池生成页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createLoopRoute,
  createPoolPlan,
  deleteLoopRoute,
  generateDailyPools,
  listLoopRoutes,
  listPoolPlans,
  type LoopRouteVO,
  type PoolPlanVO,
} from '@/api/flight-capacity'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const activeTab = ref('routes')
const routes = ref<LoopRouteVO[]>([])
const plans = ref<PoolPlanVO[]>([])

const routeDialog = ref(false)
const routeForm = reactive({
  flightSession: 'S26',
  loopCode: 'PVG-LAX-PVG',
  regionCode: 'US',
  startDate: new Date().toISOString().slice(0, 10),
  endDate: new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10),
  depAirport: 'PVG',
  arrAirport: 'LAX',
  outFlightNo: 'CK221',
  inFlightNo: 'CK222',
  fltWeek: '1234567',
})

const poolDialog = ref(false)
const poolForm = reactive({
  flightSession: 'S26',
  flightCarrierNo: 'CK221',
  actype: 'B77F',
  regionCode: 'US',
  fltWeekBj: '1234567',
  dri: 'I',
  startDate: new Date().toISOString().slice(0, 10),
  endDate: new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10),
  depAirport: 'PVG',
  arrAirport: 'LAX',
  depTimeBj: '01:30:00',
  arrTimeBj: '13:30:00',
})

async function loadAll() {
  loading.value = true
  try {
    const [rRes, pRes] = await Promise.all([listLoopRoutes(), listPoolPlans()])
    routes.value = rRes.data.data
    plans.value = pRes.data.data
  } finally {
    loading.value = false
  }
}

async function submitRoute() {
  await createLoopRoute({
    flightSession: routeForm.flightSession,
    loopCode: routeForm.loopCode,
    regionCode: routeForm.regionCode,
    startDate: routeForm.startDate,
    endDate: routeForm.endDate,
    legs: [
      { flightNo: routeForm.outFlightNo, depAirport: routeForm.depAirport, arrAirport: routeForm.arrAirport, fltWeek: routeForm.fltWeek },
      { flightNo: routeForm.inFlightNo, depAirport: routeForm.arrAirport, arrAirport: routeForm.depAirport, fltWeek: routeForm.fltWeek },
    ],
  })
  routeDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function handleDeleteRoute(row: LoopRouteVO) {
  await deleteLoopRoute(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAll()
}

async function submitPool() {
  await createPoolPlan({
    flightSession: poolForm.flightSession,
    flightCarrierNo: poolForm.flightCarrierNo,
    actype: poolForm.actype,
    regionCode: poolForm.regionCode,
    fltWeekBj: poolForm.fltWeekBj,
    dri: poolForm.dri,
    startDate: poolForm.startDate,
    endDate: poolForm.endDate,
    stops: [
      { depAirport: poolForm.depAirport, arrAirport: poolForm.arrAirport, depTimeBj: poolForm.depTimeBj, arrTimeBj: poolForm.arrTimeBj },
    ],
  })
  poolDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function handleGenerateDaily(row: PoolPlanVO) {
  const res = await generateDailyPools(row.id)
  ElMessage.success(t('cargo.flight.generatedDailyPools', { count: res.data.data }))
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.flight.poolPlanTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.poolPlanDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'flight:pool:create'" type="primary" @click="routeDialog = true">
          {{ t('cargo.flight.createLoopRoute') }}
        </el-button>
        <el-button v-permission="'flight:pool:create'" type="success" @click="poolDialog = true">
          {{ t('cargo.flight.createPoolPlan') }}
        </el-button>
        <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.flight.tabLoopRoutes')" name="routes">
          <el-table :data="routes" stripe border>
            <el-table-column :label="t('cargo.flight.seasonCode')" prop="flightSession" width="95" />
            <el-table-column :label="t('cargo.flight.routeCode')" prop="loopCode" width="160" />
            <el-table-column :label="t('cargo.flight.loopAirports')" prop="loopAirports" min-width="180" />
            <el-table-column :label="t('cargo.common.flightNo')" prop="flightNos" width="140" />
            <el-table-column :label="t('cargo.common.startDate')" prop="startDate" width="115" />
            <el-table-column :label="t('cargo.common.actions')" width="110">
              <template #default="{ row }">
                <el-button v-permission="'flight:pool:delete'" link type="danger" @click="handleDeleteRoute(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.flight.tabPoolPlans')" name="pools">
          <el-table :data="plans" stripe border>
            <el-table-column :label="t('cargo.flight.seasonCode')" prop="flightSession" width="90" />
            <el-table-column :label="t('cargo.common.flightNo')" prop="flightCarrierNo" width="110" />
            <el-table-column :label="t('cargo.common.actype')" prop="actype" width="90" />
            <el-table-column :label="t('cargo.flight.weekDay')" prop="fltWeekBj" width="105" />
            <el-table-column :label="t('cargo.common.startDate')" prop="startDate" width="115" />
            <el-table-column :label="t('cargo.common.endDate')" prop="endDate" width="115" />
            <el-table-column :label="t('cargo.common.actions')" width="160">
              <template #default="{ row }">
                <el-button v-permission="'flight:pool:update'" link type="primary" @click="handleGenerateDaily(row)">
                  {{ t('cargo.flight.generateDailyPool') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="routeDialog" :title="t('cargo.flight.createLoopRoute')" width="500px">
      <el-form :model="routeForm" label-width="120px">
        <el-form-item :label="t('cargo.flight.seasonCode')"><el-input v-model="routeForm.flightSession" /></el-form-item>
        <el-form-item :label="t('cargo.flight.routeCode')"><el-input v-model="routeForm.loopCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')"><el-input v-model="routeForm.depAirport" /></el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')"><el-input v-model="routeForm.arrAirport" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')"><el-input v-model="routeForm.outFlightNo" /></el-form-item>
        <el-form-item :label="t('cargo.flight.weekDay')"><el-input v-model="routeForm.fltWeek" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="routeDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitRoute">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="poolDialog" :title="t('cargo.flight.createPoolPlan')" width="500px">
      <el-form :model="poolForm" label-width="120px">
        <el-form-item :label="t('cargo.flight.seasonCode')"><el-input v-model="poolForm.flightSession" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')"><el-input v-model="poolForm.flightCarrierNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.actype')"><el-input v-model="poolForm.actype" /></el-form-item>
        <el-form-item :label="t('cargo.flight.weekDay')"><el-input v-model="poolForm.fltWeekBj" /></el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker v-model="poolForm.startDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.endDate')">
          <el-date-picker v-model="poolForm.endDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="poolDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitPool">{{ t('cargo.common.save') }}</el-button>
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
