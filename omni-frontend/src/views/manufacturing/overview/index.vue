<script setup lang="ts">
/** 制造执行概览页：汇总 MRP 计划、工单、工作中心与费率指标，提供各子域快捷入口。 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { listPlans, listRates, listWorkCenters, listWorkOrders } from '@/api/manufacturing'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const metrics = reactive<{
  planCount: number | null
  workOrderCount: number | null
  workCenterCount: number | null
  rateCount: number | null
}>({
  planCount: null,
  workOrderCount: null,
  workCenterCount: null,
  rateCount: null,
})

const entries = [
  { key: 'plan', titleKey: 'common.manufacturingPlan', path: '/admin/manufacturing/plan', metricKey: 'planCount' as const },
  { key: 'work-order', titleKey: 'common.manufacturingWorkOrder', path: '/admin/manufacturing/work-order', metricKey: 'workOrderCount' as const },
  { key: 'cost', titleKey: 'common.manufacturingCost', path: '/admin/manufacturing/cost', metricKey: 'workOrderCount' as const },
  { key: 'rate', titleKey: 'common.manufacturingRate', path: '/admin/manufacturing/rate', metricKey: 'rateCount' as const },
]

/** 并发加载制造执行各域计数指标。 */
async function loadOverview() {
  loading.value = true
  try {
    await Promise.allSettled([
      listPlans().then((res) => {
        metrics.planCount = res.data.data.length
      }),
      listWorkOrders().then((res) => {
        metrics.workOrderCount = res.data.data.length
      }),
      listWorkCenters().then((res) => {
        metrics.workCenterCount = res.data.data.length
      }),
      listRates().then((res) => {
        metrics.rateCount = res.data.data.length
      }),
    ])
  } finally {
    loading.value = false
  }
}

function navigateTo(path: string) {
  void router.push(path)
}

onMounted(() => {
  void loadOverview()
})
</script>

<template>
  <div v-loading="loading" class="erp-overview-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('manufacturingPage.management') }}</h1>
        <p class="omni-page-header__desc">{{ t('manufacturingPage.overviewDesc') }}</p>
      </div>
      <el-button @click="loadOverview">{{ t('common.refresh') }}</el-button>
    </header>

    <section class="erp-kpi-grid">
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('manufacturingPage.planCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.planCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('manufacturingPage.workOrderCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.workOrderCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('manufacturingPage.workCenterCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.workCenterCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('manufacturingPage.rateCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.rateCount ?? '—' }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('manufacturingPage.quickEntries') }}</h2>
      </div>
      <div class="erp-quick-grid">
        <button
          v-for="entry in entries"
          :key="entry.key"
          type="button"
          class="omni-bento-tile erp-quick-tile"
          @click="navigateTo(entry.path)"
        >
          <span class="erp-quick-tile__title">{{ t(entry.titleKey) }}</span>
          <span class="erp-quick-tile__metric omni-num">{{ metrics[entry.metricKey] ?? '—' }}</span>
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped lang="scss">
.erp-overview-page {
  display: grid;
  gap: 16px;
}

.erp-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 14px;
}

.erp-kpi-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 18px;
}

.erp-kpi-card__label {
  color: var(--omni-text-secondary);
  font-size: 13px;
}

.erp-kpi-card__value {
  color: var(--omni-text-primary);
  font-size: 26px;
  font-weight: 600;
  line-height: 1.2;
}

.erp-quick-section {
  padding: 18px;
}

.erp-section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;

  h2 {
    margin: 0;
    font-size: 15px;
    font-weight: 600;
    color: var(--omni-text-primary);
  }
}

.erp-quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
}

.erp-quick-tile {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 14px 16px;
  text-align: left;
  cursor: pointer;
}

.erp-quick-tile__title {
  color: var(--omni-text-primary);
  font-size: 14px;
  font-weight: 500;
}

.erp-quick-tile__metric {
  color: var(--omni-brand-primary);
  font-size: 16px;
  font-weight: 600;
}
</style>
