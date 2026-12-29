<script setup lang="ts">
/** 订舱申请与管理页：支持有运单/无运单创建、Mod7 校验、RFS 卡车附件上传与删除。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  createReservation,
  deleteReservation,
  pageReservations,
  uploadRfsAttachment,
  type ReservationVO,
} from '@/api/booking-reservation'
import {
  CARGO_DATE_FORMAT,
  isPositiveDecimalString,
  isValidAwbMod7,
} from '@/composables/useCargoValidation'

const { t } = useI18n()

const loading = ref(false)
const drawerVisible = ref(false)
const submitting = ref(false)
const rows = ref<ReservationVO[]>([])
const total = ref(0)

const query = reactive({
  pageNum: 1,
  pageSize: 20,
  origin: '',
  dest: '',
  awbNo: '',
})

const form = reactive({
  awbPrefix: '112',
  awbNo: '',
  ownParticipantCode: 'AGT001',
  accAgentCode: 'SH0001',
  origin: 'PVG',
  transfer1: '',
  dest: 'LAX',
  di: 'I',
  pieces: 10,
  weight: '120.000',
  chargeWeight: '120.000',
  volume: '0.800',
  cargoDesc: 'GENERAL CARGO',
  sphcd: '',
  salesPolicyCode: 'SP-GEN',
  remarks: '',
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  reqUldText: '1(AKE)',
  attachmentUploadIds: [] as string[],
})

async function loadTable() {
  loading.value = true
  try {
    const res = await pageReservations({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      origin: query.origin || undefined,
      dest: query.dest || undefined,
      awbNo: query.awbNo || undefined,
    })
    rows.value = res.data.data.records
    total.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

async function handleFileSelect(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  const res = await uploadRfsAttachment(file)
  form.attachmentUploadIds.push(res.data.data.uploadId)
  ElMessage.success(t('cargo.common.operationSuccess'))
}

async function handleCreate() {
  if (form.awbNo.trim() && !isValidAwbMod7(form.awbNo)) {
    ElMessage.warning(t('cargo.common.mod7Invalid'))
    return
  }
  if (!isPositiveDecimalString(form.weight) || !isPositiveDecimalString(form.volume)) {
    ElMessage.warning(t('cargo.common.decimalInvalid'))
    return
  }
  submitting.value = true
  try {
    const reqUld = form.reqUldText.trim()
      ? form.reqUldText.split(',').map((s) => s.trim()).filter(Boolean)
      : undefined
    await createReservation({
      awbPrefix: form.awbNo.trim() ? form.awbPrefix.trim() : undefined,
      awbNo: form.awbNo.trim() || undefined,
      ownParticipantCode: form.ownParticipantCode.trim(),
      accAgentCode: form.accAgentCode.trim() || undefined,
      origin: form.origin.trim().toUpperCase(),
      transfer1: form.transfer1.trim().toUpperCase() || undefined,
      dest: form.dest.trim().toUpperCase(),
      di: form.di,
      pieces: form.pieces,
      weight: form.weight.trim(),
      chargeWeight: form.chargeWeight.trim(),
      volume: form.volume.trim(),
      cargoDesc: form.cargoDesc.trim(),
      sphcd: form.sphcd.trim() || undefined,
      salesPolicyCode: form.salesPolicyCode.trim() || undefined,
      remarks: form.remarks.trim() || undefined,
      attachmentUploadIds: form.attachmentUploadIds.length ? form.attachmentUploadIds : undefined,
      segments: [
        {
          depAirportCode: form.origin.trim().toUpperCase(),
          arrAirportCode: (form.transfer1.trim() || form.dest.trim()).toUpperCase(),
          carrierCode: form.carrierCode.trim().toUpperCase(),
          flightNo: form.flightNo.trim().toUpperCase(),
          flightDate: form.flightDate,
          reqPieces: form.pieces,
          reqWeight: form.weight.trim(),
          reqChargeWeight: form.chargeWeight.trim(),
          reqVolume: form.volume.trim(),
          reqUld,
          salesPolicyCode: form.salesPolicyCode.trim() || undefined,
        },
      ],
    })
    drawerVisible.value = false
    form.attachmentUploadIds = []
    ElMessage.success(t('cargo.common.saveSuccess'))
    await loadTable()
  } finally {
    submitting.value = false
  }
}

async function handleDelete(row: ReservationVO) {
  await deleteReservation(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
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
        <h1 class="omni-page-header__title">{{ t('cargo.booking.reservationTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.reservationDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button
          v-permission="'booking:reservation:create'"
          type="primary"
          @click="drawerVisible = true"
        >
          {{ t('cargo.booking.newReservation') }}
        </el-button>
        <el-button @click="loadTable">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="query" class="cargo-filter-bar">
        <el-form-item :label="t('cargo.common.origin')">
          <el-input v-model="query.origin" clearable style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.dest')">
          <el-input v-model="query.dest" clearable style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.awbNo')">
          <el-input v-model="query.awbNo" clearable style="width: 140px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadTable">{{ t('cargo.common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" stripe border>
        <el-table-column :label="t('cargo.booking.reservationNo')" prop="reservationNo" width="150" />
        <el-table-column :label="t('cargo.common.awbNo')" width="140">
          <template #default="{ row }">
            {{ row.awbNo ? `${row.awbPrefix}-${row.awbNo}` : row.awbType }}
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.origin')" prop="origin" width="85" />
        <el-table-column :label="t('cargo.common.dest')" prop="dest" width="85" />
        <el-table-column :label="t('cargo.common.agentCode')" prop="ownParticipantCode" width="110" />
        <el-table-column :label="t('cargo.common.pieces')" prop="pieces" width="80" />
        <el-table-column :label="t('cargo.common.weight')" prop="weight" width="110" />
        <el-table-column :label="t('cargo.common.volume')" prop="volume" width="100" />
        <el-table-column :label="t('cargo.common.salesPolicy')" prop="salesPolicyCode" width="110" />
        <el-table-column :label="t('cargo.pricing.totalCharge')" prop="fee" width="115" />
        <el-table-column :label="t('cargo.common.status')" width="120">
          <template #default="{ row }">
            <el-tag
              v-for="seg in row.segments"
              :key="seg.id"
              :type="seg.status === 'SS' ? 'success' : seg.status === 'UU' ? 'danger' : 'warning'"
              size="small"
              class="cargo-seg-tag"
            >
              {{ seg.carrierCode }}{{ seg.flightNo }} {{ seg.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.actions')" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'booking:reservation:delete'"
              link
              type="danger"
              @click="handleDelete(row)"
            >
              {{ t('cargo.common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="cargo-pager">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="loadTable"
        />
      </div>
    </el-card>

    <el-drawer v-model="drawerVisible" :title="t('cargo.booking.newReservation')" size="540px">
      <el-form :model="form" label-width="125px">
        <el-form-item :label="t('cargo.common.awbPrefix')">
          <el-input v-model="form.awbPrefix" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.awbNo')">
          <el-input v-model="form.awbNo" maxlength="8" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.agentCode')">
          <el-input v-model="form.ownParticipantCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.origin')">
          <el-input v-model="form.origin" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.dest')">
          <el-input v-model="form.dest" maxlength="3" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="form.carrierCode" maxlength="2" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="form.flightNo" maxlength="5" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="form.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.pieces')">
          <el-input-number v-model="form.pieces" :min="1" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.weight')">
          <el-input v-model="form.weight" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.chargeWeight')">
          <el-input v-model="form.chargeWeight" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.volume')">
          <el-input v-model="form.volume" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.salesPolicy')">
          <el-input v-model="form.salesPolicyCode" />
        </el-form-item>
        <el-form-item :label="t('cargo.booking.reqUld')">
          <el-input v-model="form.reqUldText" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.cargoDesc')">
          <el-input v-model="form.cargoDesc" />
        </el-form-item>
        <el-form-item :label="t('cargo.booking.rfsAttachment')">
          <input type="file" @change="handleFileSelect" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="handleCreate">
            {{ t('cargo.common.submit') }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-drawer>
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
.cargo-filter-bar {
  margin-bottom: 12px;
}
.cargo-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.cargo-seg-tag {
  margin-right: 4px;
}
</style>
