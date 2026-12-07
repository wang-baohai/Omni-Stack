<script setup lang="ts">
/** 销售管理概览页：聚合报价与订单规模指标，并提供快捷业务入口。 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { getSalesModuleInfo, listOrders, listQuotes, type SalesModuleInfo } from '@/api/sales'

const router = useRouter()
const { t } = useI18n()

const loading = ref(false)
const moduleInfo = ref<SalesModuleInfo>()
const metrics = reactive<{ quoteCount: number | null; orderCount: number | null }>({
  quoteCount: null,
  orderCount: null,
})

const entries = [
  { key: 'quote', titleKey: 'common.salesQuote', path: '/admin/sales/quote', metricKey: 'quoteCount' as const },
  { key: 'order', titleKey: 'common.salesOrder', path: '/admin/sales/order', metricKey: 'orderCount' as const },
]

/** 并发加载销售服务状态、报价总数与订单总数。 */
async function loadOverview() {
  loading.value = true
  try {
    await Promise.allSettled([
      getSalesModuleInfo().then((res) => {
        moduleInfo.value = res.data.data
      }),
      listQuotes(1, 1).then((res) => {
        metrics.quoteCount = res.data.data.total
      }),
      listOrders(1, 1).then((res) => {
        metrics.orderCount = res.data.data.total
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
        <h1 class="omni-page-header__title">{{ t('sales.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('sales.overviewDesc') }}</p>
      </div>
      <div class="erp-overview-page__actions">
        <el-tag v-if="moduleInfo" type="success" effect="light">
          {{ moduleInfo.serviceId }} · {{ moduleInfo.status }}
        </el-tag>
        <el-button @click="loadOverview">{{ t('common.refresh') }}</el-button>
      </div>
    </header>

    <section class="erp-kpi-grid">
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('sales.quoteCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.quoteCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('sales.orderCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.orderCount ?? '—' }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('sales.quickEntries') }}</h2>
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

.erp-overview-page__actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.erp-kpi-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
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
