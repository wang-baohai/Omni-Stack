<script setup lang="ts">
/** 产品与运价概览页：展示产品、销售政策、阶梯运价、协议考核量、112 号段与航班成本指标。 */
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { getPricingOverview, type PricingOverviewVO } from '@/api/pricing'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const overview = ref<PricingOverviewVO>({
  onlineProductCount: 0,
  activePolicyCount: 0,
  activeTariffCount: 0,
  activeQuotaCount: 0,
  activeAwbRangeCount: 0,
  flightCostCount: 0,
  policyCountByApplyType: {},
})

const entries = [
  { key: 'tariff', titleKey: 'common.pricingTariff', path: '/admin/pricing/tariff' },
  { key: 'masterData', titleKey: 'common.pricingMasterData', path: '/admin/pricing/master-data' },
  { key: 'agreement', titleKey: 'common.pricingAgreement', path: '/admin/pricing/agreement' },
  { key: 'special', titleKey: 'common.pricingSpecialTariff', path: '/admin/pricing/special-tariff' },
  { key: 'calcMonitor', titleKey: 'common.pricingCalcMonitor', path: '/admin/pricing/calc-monitor' },
  { key: 'quota', titleKey: 'common.pricingAgreementQuota', path: '/admin/pricing/agreement-quota' },
  { key: 'awb', titleKey: 'common.pricingAwbStock', path: '/admin/pricing/awb-stock' },
]

async function loadData() {
  loading.value = true
  try {
    const res = await getPricingOverview()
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
        <h1 class="omni-page-header__title">{{ t('cargo.pricing.overviewTitle') }}</h1>
        <p class="omni-page-header__desc">{{ t('cargo.pricing.overviewDesc') }}</p>
      </div>
      <el-button @click="loadData">{{ t('cargo.common.refresh') }}</el-button>
    </header>

    <section class="cargo-kpi-grid">
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.pricing.totalProducts') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.onlineProductCount }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.pricing.totalPolicies') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.activePolicyCount }}</strong>
        <span class="cargo-kpi-sub">
          112: {{ overview.policyCountByApplyType['112'] ?? 0 }} / SPA: {{ overview.policyCountByApplyType['SPA'] ?? 0 }}
        </span>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.pricing.totalTariffs') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.activeTariffCount }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.pricing.totalQuotas') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.activeQuotaCount }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.pricing.tabAwbStock') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.activeAwbRangeCount }}</strong>
      </div>
      <div class="omni-bento-card cargo-kpi-card">
        <span class="cargo-kpi-label">{{ t('cargo.pricing.tabFlightCost') }}</span>
        <strong class="cargo-kpi-value omni-num">{{ overview.flightCostCount }}</strong>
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
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 14px;
}
.cargo-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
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
.cargo-kpi-sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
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
