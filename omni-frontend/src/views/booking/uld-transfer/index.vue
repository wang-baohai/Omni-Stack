<script setup lang="ts">
/** 板箱调拨订舱页：专用 112 无运单空板箱调拨订舱查询与创建。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createUldTransferBooking,
  pageUldTransferBookings,
  type ReservationVO,
} from '@/api/booking-reservation'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const dialogVisible = ref(false)
const rows = ref<ReservationVO[]>([])

const form = reactive({
  ownParticipantCode: 'ULD_OPS',
  origin: 'PVG',
  dest: 'LAX',
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  pieces: 2,
  weight: '200.000',
  chargeWeight: '200.000',
  volume: '2.000',
  cargoDesc: 'EMPTY ULD TRANSFER',
  salesPolicyCode: 'SP-ULD',
})

async function loadTable() {
  loading.value = true
  try {
    const res = await pageUldTransferBookings({ pageNum: 1, pageSize: 30 })
    rows.value = res.data.data.records
  } finally {
    loading.value = false
  }
}

async function handleCreate() {
  await createUldTransferBooking({
    ownParticipantCode: form.ownParticipantCode,
    origin: form.origin,
    dest: form.dest,
    di: 'I',
    pieces: form.pieces,
    weight: form.weight,
    chargeWeight: form.chargeWeight,
    volume: form.volume,
    cargoDesc: form.cargoDesc,
    salesPolicyCode: form.salesPolicyCode,
    segments: [
      {
        depAirportCode: form.origin,
        arrAirportCode: form.dest,
        carrierCode: form.carrierCode,
        flightNo: form.flightNo,
        flightDate: form.flightDate,
        reqPieces: form.pieces,
        reqWeight: form.weight,
        reqChargeWeight: form.chargeWeight,
        reqVolume: form.volume,
        salesPolicyCode: form.salesPolicyCode,
      },
    ],
  })
  dialogVisible.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadTable()
}

onMounted(() => {
  void loadTable()
})
</script>

<template>
  <div class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.uldTransferTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.uldTransferDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'booking:uld-transfer:write'" type="primary" @click="dialogVisible = true">
          {{ t('cargo.common.create') }}
        </el-button>
        <el-button @click="loadTable">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="rows" stripe border>
        <el-table-column :label="t('cargo.booking.reservationNo')" prop="reservationNo" width="160" />
        <el-table-column :label="t('cargo.common.origin')" prop="origin" width="90" />
        <el-table-column :label="t('cargo.common.dest')" prop="dest" width="90" />
        <el-table-column :label="t('cargo.common.pieces')" prop="pieces" width="85" />
        <el-table-column :label="t('cargo.common.weight')" prop="weight" width="110" />
        <el-table-column :label="t('cargo.common.salesPolicy')" prop="salesPolicyCode" width="120" />
        <el-table-column :label="t('cargo.common.cargoDesc')" prop="cargoDesc" min-width="180" />
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="t('cargo.common.create')" width="460px">
      <el-form :model="form" label-width="110px">
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="form.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="form.dest" /></el-form-item>
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="form.carrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')"><el-input v-model="form.flightNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="form.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.pieces')"><el-input-number v-model="form.pieces" :min="1" /></el-form-item>
        <el-form-item :label="t('cargo.common.weight')"><el-input v-model="form.weight" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="handleCreate">{{ t('cargo.common.submit') }}</el-button>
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
