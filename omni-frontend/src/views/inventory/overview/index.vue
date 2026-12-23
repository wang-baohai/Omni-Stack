<script setup lang="ts">
/** 库存管理概览页：展示本仓盘点汇总、常用仓库 SKU 实时余额速查及快捷业务入口。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  getInventoryBalance,
  getInventoryModuleInfo,
  listInventoryStocktakes,
  type InventoryBalanceView,
  type InventoryModuleInfo,
} from '@/api/inventory'
import { usePermissionStore } from '@/stores/permission'

interface QuickEntry {
  key: string
  titleKey: string
  path: string
  permission: string
}

const router = useRouter()
const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const moduleInfo = ref<InventoryModuleInfo>()
const stocktakeCount = ref<number | null>(null)
const balance = ref<InventoryBalanceView | null>(null)
const quickQuery = reactive({
  warehouseCode: 'WH-PILOT-01',
  skuCode: 'SKU-PILOT-001',
})

const entries: QuickEntry[] = [
  {
    key: 'balance',
    titleKey: 'common.inventoryBalance',
    path: '/admin/inventory/balance',
    permission: 'inventory:balance:list',
  },
  {
    key: 'stocktake',
    titleKey: 'common.inventoryStocktake',
    path: '/admin/inventory/stocktake',
    permission: 'inventory:stocktake:list',
  },
  {
    key: 'receipt-status',
    titleKey: 'common.inventoryReceiptStatus',
    path: '/admin/inventory/receipt-status',
    permission: 'inventory:receipt:status',
  },
  {
    key: 'warehouse',
    titleKey: 'common.inventoryWarehouse',
    path: '/admin/inventory/warehouse',
    permission: 'inventory:warehouse:list',
  },
]

const visibleEntries = computed(() =>
  entries.filter((entry) => permissionStore.hasPermission(entry.permission)),
)

/** 按当前权限加载库存模块状态、盘点统计与实时余额样例。 */
async function loadOverview() {
  loading.value = true
  try {
    const tasks: Array<Promise<void>> = [
      getInventoryModuleInfo().then((res) => {
        moduleInfo.value = res.data.data
      }),
    ]
    if (permissionStore.hasPermission('inventory:stocktake:list')) {
      tasks.push(
        listInventoryStocktakes({
          warehouseCode: quickQuery.warehouseCode.trim() || 'WH-PILOT-01',
          page: 1,
          size: 1,
        }).then((res) => {
          stocktakeCount.value = res.data.data.total
        }),
      )
    }
    if (
      permissionStore.hasPermission('inventory:balance:list')
      && quickQuery.warehouseCode.trim()
      && quickQuery.skuCode.trim()
    ) {
      tasks.push(
        getInventoryBalance({
          warehouseCode: quickQuery.warehouseCode.trim(),
          skuCode: quickQuery.skuCode.trim(),
        }).then((res) => {
          balance.value = res.data.data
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
        <h1 class="omni-page-header__title">{{ t('inventory.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('inventory.overviewDesc') }}</p>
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
        <span class="erp-kpi-card__label">{{ t('inventory.stocktakeCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ stocktakeCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('inventory.availableQty') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ balance?.availableQty ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('inventory.stockValue') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ balance?.value ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('inventory.avgCost') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ balance?.avgCost ?? '—' }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('inventory.quickEntries') }}</h2>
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
          <span class="erp-quick-tile__arrow">→</span>
        </button>
      </div>
      <el-empty v-else :description="t('inventory.empty')" />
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

.erp-quick-tile__arrow {
  color: var(--omni-brand-primary);
  font-size: 15px;
}
</style>
