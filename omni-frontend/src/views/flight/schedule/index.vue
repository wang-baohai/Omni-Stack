<script setup lang="ts">
/** 航班动态与仿真排班页：支持 14 天排班一键生成、航班查询、状态流转与换机型。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import {
  changeFlightStatus,
  generate14DaySchedule,
  pageFlightDynamics,
  updateFlightDynamic,
  type FlightDynamicLegVO,
} from '@/api/flight'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()

const loading = ref(false)
const generating = ref(false)
const rows = ref<FlightDynamicLegVO[]>([])
const total = ref(0)

const query = reactive({
  pageNum: 1,
  pageSize: 20,
  startDate: '',
  endDate: '',
  carrierCode: '',
  flightNo: '',
  depAirportCode: '',
  arrAirportCode: '',
})

const swapVisible = ref(false)
const swapForm = reactive({
  legId: 0,
  actype: '',
})

/** 分页查询航班动态航段。 */
async function loadTable() {
  loading.value = true
  try {
    const res = await pageFlightDynamics({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      startDate: query.startDate || undefined,
      endDate: query.endDate || undefined,
      carrierCode: query.carrierCode || undefined,
      flightNo: query.flightNo || undefined,
      depAirportCode: query.depAirportCode || undefined,
      arrAirportCode: query.arrAirportCode || undefined,
    })
    rows.value = res.data.data.records
    total.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

/** 触发未来 14 天仿真排班幂等生成。 */
async function handleGenerate14Days() {
  generating.value = true
  try {
    const res = await generate14DaySchedule(14)
    const count = (res.data.data?.createdLegs ?? 0) + (res.data.data?.skippedLegs ?? 0)
    ElMessage.success(t('cargo.flight.generatedCount', { count }))
    await loadTable()
  } finally {
    generating.value = false
  }
}

/** 切换航班状态。 */
async function handleStatusChange(row: FlightDynamicLegVO, status: string) {
  await changeFlightStatus(row.id, status)
  ElMessage.success(t('cargo.common.operationSuccess'))
  await loadTable()
}

/** 打开换机型弹窗。 */
function openSwapDialog(row: FlightDynamicLegVO) {
  swapForm.legId = row.id
  swapForm.actype = row.actype
  swapVisible.value = true
}

/** 提交换机型修改。 */
async function submitSwapAircraft() {
  await updateFlightDynamic(swapForm.legId, { actype: swapForm.actype })
  swapVisible.value = false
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
        <h1 class="omni-page-header__title">{{ t('cargo.flight.scheduleTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.scheduleDesc') }}</p>
      </div>
      <div class="cargo-actions">
        <el-button
          v-permission="'flight:schedule:generate'"
          type="primary"
          :loading="generating"
          @click="handleGenerate14Days"
        >
          {{ t('cargo.flight.generate14Days') }}
        </el-button>
        <el-button @click="loadTable">{{ t('cargo.common.refresh') }}</el-button>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="query" class="cargo-filter-bar">
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="query.carrierCode" clearable style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="query.flightNo" clearable style="width: 110px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.depAirport')">
          <el-input v-model="query.depAirportCode" clearable style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')">
          <el-input v-model="query.arrAirportCode" clearable style="width: 90px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.startDate')">
          <el-date-picker
            v-model="query.startDate"
            type="date"
            :value-format="CARGO_DATE_FORMAT"
            style="width: 150px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadTable">{{ t('cargo.common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" stripe border>
        <el-table-column :label="t('cargo.common.carrier')" prop="carrierCode" width="85" />
        <el-table-column :label="t('cargo.common.flightNo')" prop="flightNo" width="95" />
        <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
        <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="90" />
        <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="90" />
        <el-table-column :label="t('cargo.common.actype')" prop="actype" width="95" />
        <el-table-column :label="t('cargo.flight.flightStatus')" prop="flightStatus" width="110">
          <template #default="{ row }">
            <el-tag :type="row.flightStatus === 'CANCEL' ? 'danger' : 'success'" size="small">
              {{ row.flightStatus }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('cargo.flight.planDepTime')" prop="planDepTimeLc" min-width="165" />
        <el-table-column :label="t('cargo.flight.planArrTime')" prop="planArrTimeLc" min-width="165" />
        <el-table-column :label="t('cargo.common.actions')" width="220" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'flight:schedule:update'"
              link
              type="primary"
              @click="openSwapDialog(row)"
            >
              {{ t('cargo.flight.changeAircraft') }}
            </el-button>
            <el-button
              v-if="row.flightStatus !== 'DELAY'"
              v-permission="'flight:schedule:update'"
              link
              type="warning"
              @click="handleStatusChange(row, 'DELAY')"
            >
              {{ t('cargo.flight.changeStatus') }}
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

    <el-dialog v-model="swapVisible" :title="t('cargo.flight.changeAircraft')" width="420px">
      <el-form :model="swapForm" label-width="100px">
        <el-form-item :label="t('cargo.common.actype')">
          <el-input v-model="swapForm.actype" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="swapVisible = false">{{ t('cargo.common.cancel') }}</el-button>
        <el-button type="primary" @click="submitSwapAircraft">{{ t('cargo.common.save') }}</el-button>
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
.cargo-filter-bar {
  margin-bottom: 12px;
}
.cargo-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
