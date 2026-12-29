<script setup lang="ts">
/** 航班航线实时可用性查询页（直查四层实时视图 v_routing_availability）。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { pageRoutingAvailability, type RoutingAvailabilityVO } from '@/api/booking-execution'
import { CARGO_DATE_FORMAT } from '@/composables/useCargoValidation'

const { t } = useI18n()
const loading = ref(false)
const rows = ref<RoutingAvailabilityVO[]>([])
const total = ref(0)

const query = reactive({
  pageNum: 1,
  pageSize: 20,
  depAirportCode: 'PVG',
  arrAirportCode: '',
  carrierCode: '',
  flightDate: '',
  salesPolicyCode: '',
})

async function loadData() {
  loading.value = true
  try {
    const res = await pageRoutingAvailability({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      startDate: query.flightDate || undefined,
      endDate: query.flightDate || undefined,
      depAirportCode: query.depAirportCode || undefined,
      arrAirportCode: query.arrAirportCode || undefined,
      carrierCode: query.carrierCode || undefined,
      salesPolicyCode: query.salesPolicyCode || undefined,
    })
    rows.value = res.data.data.records
    total.value = res.data.data.total
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.booking.availabilityTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.booking.availabilityDesc') }}</p>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="query" class="cargo-toolbar">
        <el-form-item :label="t('cargo.common.depAirport')">
          <el-input v-model="query.depAirportCode" style="width: 85px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.arrAirport')">
          <el-input v-model="query.arrAirportCode" style="width: 85px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.carrier')">
          <el-input v-model="query.carrierCode" style="width: 75px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightDate')">
          <el-date-picker v-model="query.flightDate" type="date" :value-format="CARGO_DATE_FORMAT" style="width: 145px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.salesPolicy')">
          <el-input v-model="query.salesPolicyCode" style="width: 120px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadData">{{ t('cargo.common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="rows" stripe border>
        <el-table-column :label="t('cargo.common.flightNo')" width="110">
          <template #default="{ row }">{{ row.carrierCode }}{{ row.flightNo }}</template>
        </el-table-column>
        <el-table-column :label="t('cargo.common.flightDate')" prop="flightDate" width="115" />
        <el-table-column :label="t('cargo.common.depAirport')" prop="depAirportCode" width="85" />
        <el-table-column :label="t('cargo.common.arrAirport')" prop="arrAirportCode" width="85" />
        <el-table-column :label="t('cargo.common.actype')" prop="actype" width="85" />
        <el-table-column :label="t('cargo.common.salesPolicy')" prop="salesPolicyCode" width="115" />
        <el-table-column :label="t('cargo.flight.maxWeight')" prop="flightTotalWeight" width="115" />
        <el-table-column :label="t('cargo.booking.bookedWeight')" prop="flightCfmWeight" width="115" />
        <el-table-column :label="t('cargo.booking.remainingWeight')" prop="flightRemainWeight" width="115" />
        <el-table-column :label="t('cargo.booking.loadRate')" prop="realtimeBookedRateWeight" width="95" />
        <el-table-column :label="t('cargo.common.status')" width="100">
          <template #default="{ row }">
            <el-tag :type="row.spSaleStatus === 'OPEN' ? 'success' : 'info'">
              {{ row.spSaleStatus === 'OPEN' ? t('cargo.booking.saleOpen') : t('cargo.booking.saleClosed') }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-toolbar {
  margin-bottom: 12px;
}
</style>
