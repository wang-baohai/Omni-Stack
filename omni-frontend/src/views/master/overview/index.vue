<script setup lang="ts">
/** 主数据管理概览页：聚合法人、SKU、客商与待复核来源映射指标，并提供快捷业务入口。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  getMasterModuleInfo,
  listLegalEntities,
  listPartners,
  listSkus,
  listSourceMappingReviews,
  type MasterModuleInfo,
} from '@/api/master'
import { usePermissionStore } from '@/stores/permission'

interface QuickEntry {
  key: string
  titleKey: string
  path: string
  permission: string
  metricKey: 'legalEntityCount' | 'skuCount' | 'partnerCount' | 'pendingReviewCount'
}

const router = useRouter()
const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const moduleInfo = ref<MasterModuleInfo>()
const metrics = reactive<{
  legalEntityCount: number | null
  skuCount: number | null
  partnerCount: number | null
  pendingReviewCount: number | null
}>({
  legalEntityCount: null,
  skuCount: null,
  partnerCount: null,
  pendingReviewCount: null,
})

const entries: QuickEntry[] = [
  {
    key: 'legal-entity',
    titleKey: 'common.masterLegalEntity',
    path: '/admin/master/legal-entity',
    permission: 'master:legal-entity:list',
    metricKey: 'legalEntityCount',
  },
  {
    key: 'sku',
    titleKey: 'common.masterSku',
    path: '/admin/master/sku',
    permission: 'master:sku:list',
    metricKey: 'skuCount',
  },
  {
    key: 'partner',
    titleKey: 'common.masterPartner',
    path: '/admin/master/partner',
    permission: 'master:partner:list',
    metricKey: 'partnerCount',
  },
  {
    key: 'source-mapping',
    titleKey: 'common.masterSourceMapping',
    path: '/admin/master/source-mapping',
    permission: 'master:mapping:review',
    metricKey: 'pendingReviewCount',
  },
  {
    key: 'partner-review',
    titleKey: 'common.masterPartnerReview',
    path: '/admin/master/partner-review',
    permission: 'master:partner:list',
    metricKey: 'pendingReviewCount',
  },
  {
    key: 'partner-policy',
    titleKey: 'common.masterPartnerPolicy',
    path: '/admin/master/partner-policy',
    permission: 'master:policy:list',
    metricKey: 'partnerCount',
  },
  {
    key: 'partner-group',
    titleKey: 'common.masterPartnerGroup',
    path: '/admin/master/partner-group',
    permission: 'master:partner:group:list',
    metricKey: 'partnerCount',
  },
]

const visibleEntries = computed(() =>
  entries.filter((entry) => permissionStore.hasPermission(entry.permission)),
)

/** 按当前用户权限并发加载主数据各域统计指标。 */
async function loadOverview() {
  loading.value = true
  try {
    const tasks: Array<Promise<void>> = [
      getMasterModuleInfo().then((res) => {
        moduleInfo.value = res.data.data
      }),
    ]
    if (permissionStore.hasPermission('master:legal-entity:list')) {
      tasks.push(
        listLegalEntities({ page: 1, size: 1 }).then((res) => {
          metrics.legalEntityCount = res.data.data.total
        }),
      )
    }
    if (permissionStore.hasPermission('master:sku:list')) {
      tasks.push(
        listSkus({ page: 1, size: 1 }).then((res) => {
          metrics.skuCount = res.data.data.total
        }),
      )
    }
    if (permissionStore.hasPermission('master:partner:list')) {
      tasks.push(
        listPartners({ page: 1, size: 1 }).then((res) => {
          metrics.partnerCount = res.data.data.total
        }),
      )
    }
    if (permissionStore.hasPermission('master:mapping:review')) {
      tasks.push(
        listSourceMappingReviews('PENDING').then((res) => {
          metrics.pendingReviewCount = res.data.data.length
        }),
      )
    }
    await Promise.allSettled(tasks)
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
        <h1 class="omni-page-header__title">{{ t('master.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('master.overviewDesc') }}</p>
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
        <span class="erp-kpi-card__label">{{ t('master.legalEntityCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.legalEntityCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('master.skuCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.skuCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('master.partnerCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.partnerCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('master.pendingReviewCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.pendingReviewCount ?? '—' }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('master.quickEntries') }}</h2>
      </div>
      <div v-if="visibleEntries.length > 0" class="erp-quick-grid">
        <button
          v-for="entry in visibleEntries"
          :key="entry.key"
          type="button"
          class="omni-bento-tile erp-quick-tile"
          @click="navigateTo(entry.path)"
        >
          <span class="erp-quick-tile__title">{{ t(entry.titleKey) }}</span>
          <span class="erp-quick-tile__metric omni-num">
            {{ metrics[entry.metricKey] ?? '—' }}
          </span>
        </button>
      </div>
      <el-empty v-else :description="t('master.empty')" />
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
