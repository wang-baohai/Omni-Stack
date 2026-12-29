<script setup lang="ts">
/** 国际时刻 80% 执行率监控页（三口径：国内、国际、航权）。 */
import { onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { queryExecutionRate, type ExecutionRateResultVO } from '@/api/flight-capacity'

const { t } = useI18n()
const loading = ref(false)
const result = ref<ExecutionRateResultVO | null>(null)

const query = reactive({
  flightSession: 'S26',
  flightCarrierNo: 'CK221',
  rateType: 'INTERNATIONAL' as 'DOMESTIC' | 'INTERNATIONAL' | 'TRAFFIC_RIGHT',
})

async function loadData() {
  loading.value = true
  try {
    const res = await queryExecutionRate({ ...query })
    result.value = res.data.data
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
        <h1 class="omni-page-header__title">{{ t('cargo.flight.execRateTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.execRateDesc') }}</p>
      </div>
    </header>

    <el-card shadow="never">
      <el-form :inline="true" :model="query" class="cargo-toolbar">
        <el-form-item :label="t('cargo.flight.execMode')">
          <el-select v-model="query.rateType" style="width: 175px">
            <el-option :label="t('cargo.flight.modeSeasonActual')" value="INTERNATIONAL" />
            <el-option :label="t('cargo.flight.modeSeasonPlanned')" value="DOMESTIC" />
            <el-option :label="t('cargo.flight.modeCurrentPredict')" value="TRAFFIC_RIGHT" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('cargo.flight.seasonCode')">
          <el-input v-model="query.flightSession" style="width: 100px" />
        </el-form-item>
        <el-form-item :label="t('cargo.common.flightNo')">
          <el-input v-model="query.flightCarrierNo" style="width: 110px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadData">{{ t('cargo.common.search') }}</el-button>
        </el-form-item>
      </el-form>

      <el-alert
        v-if="result"
        :type="result.complianceLevel === 'PASS' ? 'success' : 'warning'"
        :title="`${result.flightCarrierNo} (${result.flightSession}) — ${t('cargo.flight.execRatePct')}: ${result.overallRate}% (${result.totalExecuted}/${result.totalPlanned})`"
        :closable="false"
        show-icon
        class="cargo-alert"
      />

      <el-table v-if="result" :data="result.weekdayDetails" stripe border>
        <el-table-column :label="t('cargo.flight.weekDay')" prop="weekday" width="100" />
        <el-table-column :label="t('cargo.flight.plannedCount')" prop="plannedNum" width="115" />
        <el-table-column :label="t('cargo.flight.executedCount')" prop="executedNum" width="115" />
        <el-table-column :label="t('cargo.flight.execRatePct')" prop="executionRate" width="125" />
        <el-table-column :label="t('cargo.flight.rule80Status')" width="140">
          <template #default="{ row }">
            <el-tag :type="row.complianceLevel === 'PASS' ? 'success' : 'danger'">
              {{ row.complianceLevel === 'PASS' ? t('cargo.flight.passed80') : t('cargo.flight.below80') }}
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
.cargo-alert {
  margin-bottom: 12px;
}
</style>
