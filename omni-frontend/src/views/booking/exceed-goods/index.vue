<script setup lang="ts">
/** 超限大件货物管理页：联动 omni-flight 机型舱门尺寸校验与 PDF 确认单导出。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  deleteExceedGoods,
  exportExceedGoodsPdf,
  loadExceedGoodsInit,
  pageExceedGoods,
  saveExceedGoods,
  type ExceedGoodsVO,
} from '@/api/booking-execution'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const rows = ref<ExceedGoodsVO[]>([])
const dialog = ref(false)
const doorHint = ref('')

const form = reactive({
  awbPrefix: '112',
  awbNo: '',
  origin: 'PVG',
  dest: 'LAX',
  carrierCode: 'MU',
  flightNo: '587',
  flightDate: new Date().toISOString().slice(0, 10),
  actype: 'B77F',
  dimsDesc: '320x200x180',
  singleMaxWeight: '1800.00',
  lengthCm: '320.00',
  widthCm: '200.00',
  heightCm: '180.00',
  status: 'UNDO',
  remark: '',
})

async function loadData() {
  loading.value = true
  try {
    const res = await pageExceedGoods({ pageNum: 1, pageSize: 50 })
    rows.value = res.data.data.records
  } finally {
    loading.value = false
  }
}

async function handleLoadInit() {
  if (!form.awbPrefix || !form.awbNo) return
  const res = await loadExceedGoodsInit(form.awbPrefix, form.awbNo)
  const d = res.data.data
  if (d.origin) form.origin = d.origin
  if (d.dest) form.dest = d.dest
  if (d.carrierCode) form.carrierCode = d.carrierCode
  if (d.flightNo) form.flightNo = d.flightNo
  if (d.flightDate) form.flightDate = d.flightDate
  if (d.actype) form.actype = d.actype
  if (d.dimsDesc) form.dimsDesc = d.dimsDesc
  doorHint.value = d.maxDoorWidthCm
    ? `${d.actype}: W<=${d.maxDoorWidthCm}cm, H<=${d.maxDoorHeightCm}cm`
    : ''
}

async function submitForm() {
  await saveExceedGoods({ ...form })
  dialog.value = false
  ElMessage.success(t('cargo.common.saveSuccess'))
  await loadData()
}

async function handleDelete(row: ExceedGoodsVO) {
  await deleteExceedGoods(row.id)
  ElMessage.success(t('cargo.common.deleteSuccess'))
  await loadData()
}

async function handleExportPdf(row: ExceedGoodsVO) {
  const res = await exportExceedGoodsPdf(row.id)
  const url = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = url
  a.download = `exceed-${row.awbPrefix}-${row.awbNo}.pdf`
  a.click()
  URL.revokeObjectURL(url)
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.exceedGoodsTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.exceedGoodsDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button v-permission="'booking:exceed:write'" type="primary" @click="dialog = true">
          {{ t('cargo.common.create') }}
        </el-button>
        <el-button @click="loadData">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-table :data="rows" stripe border>
        <el-table-column :label="t('cargo.common.awbNo')" width="145">
          <template #default="{ row }">{{ row.awbPrefix }}-{{ row.awbNo }}</template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.flightNo')" width="110">
          <template #default="{ row }">{{ row.carrierCode }}{{ row.flightNo }}</template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
        <el-table-column :label="t('cargo.common.actype')" prop="actype" width="85" />
        <el-table-column :label="t('cargo.booking.dimsDesc')" prop="dimsDesc" width="140" />
        <el-table-column :label="t('cargo.booking.doorCheck')" min-width="180">
          <template #default="{ row }">
            <el-tag :type="row.doorCheckPassed ? 'success' : 'danger'">
              {{ row.doorCheckPassed ? t('cargo.booking.doorPassed') : (row.doorCheckMessage || t('cargo.booking.doorFailed')) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.status')" prop="status" width="95" />
        <el-table-column :label="t('cargo.common.actions')" width="170">
          <template #default="{ row }">
            <el-button link type="primary" @click="handleExportPdf(row)">PDF</el-button>
            <el-button v-permission="'booking:exceed:write'" link type="danger" @click="handleDelete(row)">
              {{ t('cargo.common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog" :title="t('cargo.booking.exceedGoodsTitle')" width="560px">
      <el-form :model="form" label-width="125px">
        <el-form-item :label="t('cargo.common.awbNo')">
          <div class="cargo-inline-row">
            <el-input v-model="form.awbPrefix" style="width: 75px" />
            <el-input v-model="form.awbNo" style="width: 140px" />
            <el-button @click="handleLoadInit">{{ t('cargo.booking.loadFromAwb') }}</el-button>
          </div>
        </el-form-item>
        <el-alert v-if="doorHint" :title="doorHint" type="info" :closable="false" class="cargo-alert" />
        <el-form-item :label="t('cargo.common.origin')"><el-input v-model="form.origin" /></el-form-item>
        <el-form-item :label="t('cargo.common.dest')"><el-input v-model="form.dest" /></el-form-item>
        <el-form-item :label="t('cargo.common.carrier')"><el-input v-model="form.carrierCode" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')"><el-input v-model="form.flightNo" /></el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="form.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.actype')"><el-input v-model="form.actype" /></el-form-item>
        <el-form-item :label="t('cargo.booking.dimsDesc')"><el-input v-model="form.dimsDesc" /></el-form-item>
        <el-form-item :label="t('cargo.booking.widthCm')"><el-input v-model="form.widthCm" /></el-form-item>
        <el-form-item :label="t('cargo.booking.heightCm')"><el-input v-model="form.heightCm" /></el-form-item>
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
.cargo-inline-row {
  display: flex;
  gap: 8px;
}
.cargo-alert {
  margin-bottom: 12px;
}
</style>
