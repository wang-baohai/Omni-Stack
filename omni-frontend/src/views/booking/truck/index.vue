<script setup lang="ts">
/** 卡车包车调度管理页：支持多车型车次聚合与关联运单维护。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { deleteTruck, pageTrucks, saveTruck, type TruckVO } from '@/api/booking-execution'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const rows = ref<TruckVO[]>([])
const dialog = ref(false)

const form = reactive({
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  depAirportCode: 'PVG',
  arrAirportCode: 'SHA',
  truckType: '15T_VAN',
  truckNum: 1,
  awbPrefix: '112',
  awbNo: '',
  status: 'SCHEDULED',
  remark: '',
})

async function loadData() {
  loading.value = true
  try {
    const res = await pageTrucks({ pageNum: 1, pageSize: 50 })
    rows.value = res.data.data.records
  } finally {
    loading.value = false
  }
}

async function submitForm() {
  await saveTruck({
    carrierCode: form.carrierCode,
    flightNo: form.flightNo,
    flightDate: form.flightDate,
    depAirportCode: form.depAirportCode,
    arrAirportCode: form.arrAirportCode,
    status: form.status,
    remark: form.remark,
    details: [{ truckType: form.truckType, truckNum: form.truckNum }],
    waybills: form.awbNo ? [{ awbPrefix: form.awbPrefix, awbNo: form.awbNo }] : [],
  })
  dialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadData()
}

async function handleDelete(row: TruckVO) {
  await deleteTruck(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadData()
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.truckTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.truckDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'booking:truck:write'" type="primary" @click="dialog = true">
          {{ t('cargo.common.create') }}
        </el-button>
        <el-button @click="loadData">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-table :data="rows" stripe border>
        <el-table-column :label="t('cargo.booking.truckNo')" prop="truckNo" width="145" />
        <el-table-column :label="t('cargo.common.flightNo')" width="110">
          <template #default="{ row }">{{ row.carrierCode }}{{ row.flightNo }}</template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
        <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="85" />
        <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="85" />
        <el-table-column :label="t('cargo.booking.truckTotal')" prop="truckTotal" width="95" />
        <el-table-column :label="t('cargo.common.status')" prop="status" width="110" />
        <el-table-column :label="t('cargo.common.remark')" prop="remark" min-width="150" />
        <el-table-column :label="t('cargo.common.actions')" width="110">
          <template #default="{ row }">
            <el-button v-permission="'booking:truck:write'" link type="danger" @click="handleDelete(row)">
              {{ t('cargo.common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog" :title="t('cargo.booking.truckTitle')" width="480px">
      <el-form :model="form" label-width="120px">
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="form.carrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')"><el-input v-model="form.flightNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="form.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')"><el-input v-model="form.depAirportCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')"><el-input v-model="form.arrAirportCode" /></el-form-item>
        <el-form-item :label="t('cargo.booking.truckType')"><el-input v-model="form.truckType" /></el-form-item>
        <el-form-item :label="t('cargo.booking.truckTotal')"><el-input-number v-model="form.truckNum" :min="1" /></el-form-item>
        <el-form-item :label="t('cargo.common.awbNo')"><el-input v-model="form.awbNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.remark')"><el-input v-model="form.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitForm">{{ t('cargo.common.save') }}</el-button>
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
