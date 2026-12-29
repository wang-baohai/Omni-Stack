<script setup lang="ts">
/** 机型主数据、货舱门物理尺寸约束与机场工作时间窗配置页。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createActype,
  createActypeCabin,
  createAirportWorkConfig,
  deleteActype,
  listActypeCabins,
  listActypes,
  listAirportWorkConfigs,
  type ActypeCabinVO,
  type ActypeVO,
  type AirportWorkConfigVO,
} from '@/api/flight-capacity'

const { t } = useI18n()
const loading = ref(false)
const activeTab = ref('actypes')
const actypes = ref<ActypeVO[]>([])
const cabins = ref<ActypeCabinVO[]>([])
const workConfigs = ref<AirportWorkConfigVO[]>([])
const selectedActype = ref<ActypeVO | null>(null)

const actypeDialog = ref(false)
const actypeForm = reactive({
  actypeCode: '',
  actypeDescription: '',
  iataActypeCode: '77F',
  bodyType: 'W',
  maxPayload: '100000.000',
  maxVolume: '600.000',
  status: 'NORMAL',
})

const cabinDialog = ref(false)
const cabinForm = reactive({
  actypeId: 0,
  cabinType: 'MAIN_DECK',
  maxPayload: '70000.000',
  maxVolume: '420.000',
  floorAffordability: 5000,
  doorCode: 'MD1',
  doorName: 'Main Door',
  doorWidthCm: 305,
  doorHeightCm: 250,
})

const workDialog = ref(false)
const workForm = reactive({
  airportCode: 'PVG',
  workType: 'CURFEW',
  workStartTime: '02:00:00',
  workEndTime: '04:00:00',
  configStartDate: '2026-01-01',
  configEndDate: '2026-12-31',
  valid: 1,
  remark: '',
})

async function loadAll() {
  loading.value = true
  try {
    const [aRes, wRes] = await Promise.all([listActypes(), listAirportWorkConfigs()])
    actypes.value = aRes.data.data
    workConfigs.value = wRes.data.data
    if (selectedActype.value) {
      await loadCabins(selectedActype.value)
    }
  } finally {
    loading.value = false
  }
}

async function loadCabins(row: ActypeVO) {
  selectedActype.value = row
  const res = await listActypeCabins(row.id)
  cabins.value = res.data.data
}

async function submitActype() {
  await createActype({ ...actypeForm })
  actypeDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadAll()
}

async function handleDeleteActype(row: ActypeVO) {
  await deleteActype(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadAll()
}

function openCabinDialog() {
  if (!selectedActype.value) return
  cabinForm.actypeId = selectedActype.value.id
  cabinDialog.value = true
}

async function submitCabin() {
  await createActypeCabin({
    actypeId: cabinForm.actypeId,
    cabinType: cabinForm.cabinType,
    maxPayload: cabinForm.maxPayload,
    maxVolume: cabinForm.maxVolume,
    floorAffordability: cabinForm.floorAffordability,
    doors: [
      {
        doorCode: cabinForm.doorCode,
        doorName: cabinForm.doorName,
        doorWidthCm: cabinForm.doorWidthCm,
        doorHeightCm: cabinForm.doorHeightCm,
      },
    ],
  })
  cabinDialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  if (selectedActype.value) {
    await loadCabins(selectedActype.value)
  }
}

async function submitWorkConfig() {
  await createAirportWorkConfig({ ...workForm })
  workDialog.value = false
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
        <h1 class="omni-page-header__title">{{ t('cargo.flight.actypeTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.actypeDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'flight:airport:write'" type="primary" @click="actypeDialog = true">
          {{ t('cargo.flight.createActype') }}
        </el-button>
        <el-button @click="loadAll">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane :label="t('cargo.flight.tabActypes')" name="actypes">
          <el-table :data="actypes" stripe border highlight-current-row @row-click="loadCabins">
            <el-table-column :label="t('cargo.common.actype')" prop="actypeCode" width="110" />
            <el-table-column :label="t('cargo.flight.actypeName')" prop="actypeDescription" min-width="140" />
            <el-table-column :label="t('cargo.flight.bodyType')" prop="bodyType" width="90" />
            <el-table-column :label="t('cargo.flight.maxWeight')" prop="maxPayload" width="120" />
            <el-table-column :label="t('cargo.flight.maxVolume')" prop="maxVolume" width="120" />
            <el-table-column :label="t('cargo.flight.maxDoorWidth')" prop="maxDoorWidthCm" width="125" />
            <el-table-column :label="t('cargo.flight.maxDoorHeight')" prop="maxDoorHeightCm" width="125" />
            <el-table-column :label="t('cargo.flight.floorLimit')" prop="maxFloorAffordability" width="125" />
            <el-table-column :label="t('cargo.common.actions')" width="110">
              <template #default="{ row }">
                <el-button v-permission="'flight:airport:write'" link type="danger" @click.stop="handleDeleteActype(row)">
                  {{ t('cargo.common.delete') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div v-if="selectedActype" class="cargo-subpanel">
            <div class="cargo-subpanel-header">
              <strong>{{ selectedActype.actypeCode }} · {{ t('cargo.flight.cabinDoors') }}</strong>
              <el-button v-permission="'flight:airport:write'" size="small" type="primary" @click="openCabinDialog">
                {{ t('cargo.flight.addCabin') }}
              </el-button>
            </div>
            <el-table :data="cabins" size="small" border>
              <el-table-column :label="t('cargo.flight.cabinType')" prop="cabinType" width="130" />
              <el-table-column :label="t('cargo.flight.maxWeight')" prop="maxPayload" width="120" />
              <el-table-column :label="t('cargo.flight.maxVolume')" prop="maxVolume" width="110" />
              <el-table-column :label="t('cargo.flight.floorLimit')" prop="floorAffordability" width="120" />
              <el-table-column :label="t('cargo.flight.cabinDoors')" min-width="200">
                <template #default="{ row }">
                  {{ (row.doors || []).map((d: { doorCode: string; doorWidthCm: number; doorHeightCm: number }) => `${d.doorCode}(${d.doorWidthCm}x${d.doorHeightCm})`).join(', ') }}
                </template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <el-tab-pane :label="t('cargo.flight.tabWorkConfigs')" name="work">
          <div class="cargo-toolbar">
            <el-button v-permission="'flight:airport:write'" type="primary" @click="workDialog = true">
              {{ t('cargo.flight.addWorkConfig') }}
            </el-button>
          </div>
          <el-table :data="workConfigs" stripe border>
            <el-table-column :label="t('cargo.flight.airportCode')" prop="airportCode" width="110" />
            <el-table-column :label="t('cargo.flight.workStart')" prop="workStartTime" width="120" />
            <el-table-column :label="t('cargo.flight.workEnd')" prop="workEndTime" width="120" />
            <el-table-column :label="t('cargo.common.remark')" prop="remark" min-width="180" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="actypeDialog" :title="t('cargo.flight.createActype')" width="520px">
      <el-form :model="actypeForm" label-width="130px">
        <el-form-item :label="t('cargo.common.actype')"><el-input v-model="actypeForm.actypeCode" /></el-form-item>
        <el-form-item :label="t('cargo.flight.actypeName')"><el-input v-model="actypeForm.actypeDescription" /></el-form-item>
        <el-form-item :label="t('cargo.flight.bodyType')">
          <el-select v-model="actypeForm.bodyType">
            <el-option label="W" value="W" />
            <el-option label="N" value="N" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.flight.maxWeight')"><el-input v-model="actypeForm.maxPayload" /></el-form-item>
        <el-form-item :label="t('cargo.flight.maxVolume')"><el-input v-model="actypeForm.maxVolume" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="actypeDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitActype">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="cabinDialog" :title="t('cargo.flight.addCabin')" width="460px">
      <el-form :model="cabinForm" label-width="120px">
        <el-form-item :label="t('cargo.flight.cabinType')"><el-input v-model="cabinForm.cabinType" /></el-form-item>
        <el-form-item :label="t('cargo.flight.cabinCode')"><el-input v-model="cabinForm.doorCode" /></el-form-item>
        <el-form-item :label="t('cargo.flight.maxDoorWidth')"><el-input-number v-model="cabinForm.doorWidthCm" :min="1" /></el-form-item>
        <el-form-item :label="t('cargo.flight.maxDoorHeight')"><el-input-number v-model="cabinForm.doorHeightCm" :min="1" /></el-form-item>
        <el-form-item :label="t('cargo.flight.maxWeight')"><el-input v-model="cabinForm.maxPayload" /></el-form-item>
        <el-form-item :label="t('cargo.flight.maxVolume')"><el-input v-model="cabinForm.maxVolume" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="cabinDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitCabin">{{ t('cargo.common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="workDialog" :title="t('cargo.flight.addWorkConfig')" width="440px">
      <el-form :model="workForm" label-width="110px">
        <el-form-item :label="t('cargo.flight.airportCode')"><el-input v-model="workForm.airportCode" /></el-form-item>
        <el-form-item :label="t('cargo.flight.workStart')"><el-input v-model="workForm.workStartTime" /></el-form-item>
        <el-form-item :label="t('cargo.flight.workEnd')"><el-input v-model="workForm.workEndTime" /></el-form-item>
        <el-form-item :label="t('cargo.common.remark')"><el-input v-model="workForm.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="workDialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitWorkConfig">{{ t('cargo.common.save') }}</el-button>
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
.cargo-toolbar {
  margin-bottom: 12px;
}
.cargo-subpanel {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.cargo-subpanel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}
</style>
