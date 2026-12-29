<script setup lang="ts">
/** 舱位预设销售开关与每日配额人工重建页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  pageDailyFlightQuotas,
  pagePresetSwitches,
  rebuildSpaceByAirport,
  rebuildSpaceByFlight,
  type DailyFlightQuotaVO,
  type PresetSpSwitchVO,
} from '@/api/booking-space'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const activeTab = ref('quotas')
const loading = ref(false)
const presets = ref<PresetSpSwitchVO[]>([])
const quotas = ref<DailyFlightQuotaVO[]>([])

const rebuildForm = reactive({
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  depAirportCode: 'PVG',
  arrAirportCode: 'LAX',
})

async function loadAll() {
  loading.value = true
  try {
    const [p, q] = await Promise.all([
      pagePresetSwitches({ pageNum: 1, pageSize: 50 }),
      pageDailyFlightQuotas({ pageNum: 1, pageSize: 50 }),
    ])
    presets.value = p.data.data.records
    quotas.value = q.data.data.records
  } finally {
    loading.value = false
  }
}

async function handleRebuildFlight() {
  await rebuildSpaceByFlight({ ...rebuildForm })
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadAll()
}

async function handleRebuildAirport() {
  await rebuildSpaceByAirport({
    airportCode: rebuildForm.depAirportCode,
    startDate: rebuildForm.flightDate,
    endDate: rebuildForm.flightDate,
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
        <h1 class="omni-page-header__title">{{ t('cargo.booking.spacePresetTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.spacePresetDesc') }}</p>
      </div>
      <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="rebuildForm" class="cargo-filter-bar">
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="rebuildForm.carrierCode" style="width: 75px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="rebuildForm.flightNo" style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="rebuildForm.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 145px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')">
          <el-input v-model="rebuildForm.depAirportCode" style="width: 80px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')">
          <el-input v-model="rebuildForm.arrAirportCode" style="width: 80px" />
        </el-form-item>
        <el-form-item>
          <el-button v-permission="'booking:space:rebuild'" type="primary" @click="handleRebuildFlight">
            {{ t('cargo.booking.rebuildByFlight') }}
          </el-button>
          <el-button v-permission="'booking:space:rebuild'" @click="handleRebuildAirport">
            {{ t('cargo.booking.rebuildByAirport') }}
          </el-button>
        </el-form-item>
      </el-form>

      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.booking.tabQuotas')" name="quotas">
          <el-table :data="quotas" stripe border>
            <el-table-column :label="t('cargo.common.carrier')" prop="carrierCode" width="85" />
            <el-table-column :label="t('cargo.common.flightNo')" prop="flightNo" width="95" />
            <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="90" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="90" />
            <el-table-column :label="t('cargo.flight.maxWeight')" prop="maxWeight" width="120" />
            <el-table-column :label="t('cargo.flight.maxVolume')" prop="maxVolume" width="120" />
            <el-table-column :label="t('cargo.common.salesPolicy')" min-width="180">
              <template #default="{ row }">
                {{ (row.openPolicies || []).join(', ') }}
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.booking.tabPresets')" name="presets">
          <el-table :data="presets" stripe border>
            <el-table-column :label="t('cargo.common.awbType')" prop="scopeType" width="110" />
            <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="95" />
            <el-table-column :label="t('cargo.common.startDate')" prop="startDate" width="120" />
            <el-table-column :label="t('cargo.common.endDate')" prop="endDate" width="120" />
            <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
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
</style>
