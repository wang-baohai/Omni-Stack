<script setup lang="ts">
/** 运力与航班概览页：汇总近 14 天航段、机场、RFS 卡班与中转规则指标，并提供快捷入口。 */
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { getFlightOverview, type FlightOverviewVO } from '@/api/flight'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const overview = ref<FlightOverviewVO>({
  totalAirports: 0,
  totalRfsRoutes: 0,
  totalTransitRules: 0,
  activeLegs14Days: 0,
})

const entries = [
  { key: 'schedule', titleKey: 'common.flightSchedule', path: '/admin/flight/schedule' },
  { key: 'airportRoute', titleKey: 'common.flightAirportRoute', path: '/admin/flight/airport-route' },
  { key: 'actype', titleKey: 'common.flightActype', path: '/admin/flight/actype' },
  { key: 'seasonScr', titleKey: 'common.flightSeasonScr', path: '/admin/flight/season-scr' },
  { key: 'poolPlan', titleKey: 'common.flightPoolPlan', path: '/admin/flight/pool-plan' },
  { key: 'capacityPlan', titleKey: 'common.flightCapacityPlan', path: '/admin/flight/capacity-plan' },
  { key: 'executionRate', titleKey: 'common.flightExecutionRate', path: '/admin/flight/execution-rate' },
]

/** 加载运力概览指标。 */
async function loadData() {
  loading.value = true
  try {
    const res = await getFlightOverview()
    overview.value = res.data.data
  } finally {
    loading.value = false
  }
}

function go(path: string) {
  void router.push(path)
}

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div v-loading="loading" class="cargo-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('cargo.flight.overviewTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.flight.overviewDesc') }}</p>
      </div>
      <el-button @click="loadData">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <section class="cargo-kpi-grid">
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.flight.totalLegs') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.activeLegs14Days }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.flight.totalAirports') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.totalAirports }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.flight.totalRfsRoutes') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.totalRfsRoutes }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.flight.totalTransitRules') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.totalTransitRules }}</strong>
      </div>
    </section>

    <section class="omni-bento-card cargo-section">
      <h2 class="cargo-section-title">{{ t('cargo.common.quickEntries') }}</h2>
      <div class="cargo-quick-grid">
        <button
          v-for="item in entries"
          :key="item.key"
          type="button"
          class="omni-bento-tile cargo-quick-tile"
          @click="go(item.path)"
        >
          <span>{{ t(item.titleKey) }}</span>
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.cargo-page {
  display: grid;
  gap: 16px;
}
.cargo-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(210px, 1fr));
  gap: 14px;
}
.cargo-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 18px;
}
.cargo-kpi-label {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.cargo-kpi-value {
  font-size: 28px;
  line-height: 1.2;
}
.cargo-section {
  padding: 16px 18px;
}
.cargo-section-title {
  margin: 0 0 12px;
  font-size: 15px;
}
.cargo-quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 12px;
}
.cargo-quick-tile {
  padding: 14px 16px;
  text-align: left;
  cursor: pointer;
}
</style>
