<script setup lang="ts">
/** 财务管理概览驾驶舱：按权限聚合总账凭证、过账异常、应收往来与期间关账 KPI，并提供三分组快捷入口。 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  getClosingStatus,
  getFinanceModuleInfo,
  listArBalances,
  listExceptions,
  listVouchers,
  type FinanceModuleInfo,
} from '@/api/finance'
import { usePermissionStore } from '@/stores/permission'

interface FinanceQuickItem {
  key: string
  titleKey: string
  path: string
  permission: string
}

interface FinanceQuickGroup {
  key: string
  titleKey: string
  items: FinanceQuickItem[]
}

const router = useRouter()
const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const period = ref('2026-11')
const moduleInfo = ref<FinanceModuleInfo>()
const metrics = reactive<{
  voucherCount: number | null
  exceptionCount: number | null
  arCount: number | null
  periodStatus: string | null
}>({
  voucherCount: null,
  exceptionCount: null,
  arCount: null,
  periodStatus: null,
})

const rawGroups: FinanceQuickGroup[] = [
  {
    key: 'gl',
    titleKey: 'common.financeGl',
    items: [
      { key: 'voucher', titleKey: 'common.financeVoucher', path: '/admin/finance/voucher', permission: 'finance:voucher:list' },
      { key: 'exception', titleKey: 'common.financeException', path: '/admin/finance/exception', permission: 'finance:exception:list' },
      { key: 'closing', titleKey: 'common.financeClosing', path: '/admin/finance/closing', permission: 'finance:report:read' },
      { key: 'stocktake', titleKey: 'common.financeStocktake', path: '/admin/finance/stocktake', permission: 'finance:stocktake:list' },
      { key: 'account', titleKey: 'common.financeAccount', path: '/admin/finance/account', permission: 'finance:account:manage' },
    ],
  },
  {
    key: 'ap-ar',
    titleKey: 'common.financeApAr',
    items: [
      { key: 'partner-finance', titleKey: 'common.financePartnerFinance', path: '/admin/finance/partner-finance', permission: 'finance:payment-term:list' },
      { key: 'credit-pool', titleKey: 'common.financeCreditPool', path: '/admin/finance/credit-pool', permission: 'finance:credit:list' },
      { key: 'invoice-match', titleKey: 'common.financeInvoiceMatch', path: '/admin/finance/invoice-match', permission: 'finance:invoice:list' },
      { key: 'supplier-payment', titleKey: 'common.financeSupplierPayment', path: '/admin/finance/supplier-payment', permission: 'finance:payment:list' },
      { key: 'ar', titleKey: 'common.financeAr', path: '/admin/finance/ar', permission: 'finance:ar:list' },
      { key: 'payroll-payment', titleKey: 'common.financePayrollPayment', path: '/admin/finance/payroll-payment', permission: 'finance:payroll-payment:list' },
      { key: 'project-finance', titleKey: 'common.financeProjectFinance', path: '/admin/finance/project-finance', permission: 'project:read' },
    ],
  },
  {
    key: 'treasury-tax',
    titleKey: 'common.financeTreasuryTax',
    items: [
      { key: 'bank-statement', titleKey: 'common.financeBankStatement', path: '/admin/finance/bank-statement', permission: 'finance:bank:list' },
      { key: 'tax-receipt', titleKey: 'common.financeTaxReceipt', path: '/admin/finance/tax-receipt', permission: 'finance:tax:read' },
      { key: 'exchange-rate', titleKey: 'common.financeExchangeRate', path: '/admin/finance/exchange-rate', permission: 'finance:report:read' },
      { key: 'tax-config', titleKey: 'common.financeTaxConfig', path: '/admin/finance/tax-config', permission: 'finance:tax:read' },
    ],
  },
]

const visibleGroups = computed(() =>
  rawGroups
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => permissionStore.hasPermission(item.permission)),
    }))
    .filter((group) => group.items.length > 0),
)

const periodStatusLabel = computed(() => {
  if (!metrics.periodStatus) return '—'
  const key = `financeStatements.status.${metrics.periodStatus}`
  return t(key)
})

/** 按当前权限并发聚合财务核心指标。 */
async function loadOverview() {
  loading.value = true
  try {
    const tasks: Array<Promise<void>> = [
      getFinanceModuleInfo().then((res) => {
        moduleInfo.value = res.data.data
      }),
    ]
    if (permissionStore.hasPermission('finance:voucher:list')) {
      tasks.push(
        listVouchers({ page: 1, size: 1, periodCode: period.value }).then((res) => {
          metrics.voucherCount = res.data.data.total
        }),
      )
    }
    if (permissionStore.hasPermission('finance:exception:list')) {
      tasks.push(
        listExceptions().then((res) => {
          metrics.exceptionCount = res.data.data.length
        }),
      )
    }
    if (permissionStore.hasPermission('finance:ar:list')) {
      tasks.push(
        listArBalances().then((res) => {
          metrics.arCount = res.data.data.length
        }),
      )
    }
    if (permissionStore.hasPermission('finance:report:read')) {
      tasks.push(
        getClosingStatus(period.value).then((res) => {
          metrics.periodStatus = res.data.data.periodStatus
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
        <h1 class="omni-page-header__title">{{ t('finance.title') }}</h1>
        <p class="omni-page-header__desc">{{ t('finance.overviewDesc') }}</p>
      </div>
      <div class="erp-overview-page__actions">
        <el-tag v-if="moduleInfo" type="success" effect="light">
          {{ moduleInfo.serviceId }} · {{ moduleInfo.status }}
        </el-tag>
        <el-input v-model="period" style="width: 112px" />
        <el-button @click="loadOverview">{{ t('common.refresh') }}</el-button>
      </div>
    </header>

    <section class="erp-kpi-grid">
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('finance.voucherCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.voucherCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('finance.exceptionCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.exceptionCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('finance.arCount') }}</span>
        <strong class="erp-kpi-card__value omni-num">{{ metrics.arCount ?? '—' }}</strong>
      </div>
      <div class="omni-bento-card erp-kpi-card">
        <span class="erp-kpi-card__label">{{ t('finance.periodStatus') }}</span>
        <strong class="erp-kpi-card__value">{{ periodStatusLabel }}</strong>
      </div>
    </section>

    <section class="omni-bento-card erp-quick-section">
      <div class="erp-section-header">
        <h2>{{ t('finance.quickEntries') }}</h2>
      </div>
      <div v-if="visibleGroups.length > 0" class="finance-groups">
        <div v-for="group in visibleGroups" :key="group.key" class="omni-bento-group finance-group">
          <h3 class="finance-group__title">{{ t(group.titleKey) }}</h3>
          <div class="erp-quick-grid">
            <button
              v-for="item in group.items"
              :key="item.key"
              type="button"
              class="omni-bento-tile erp-quick-tile"
              @click="navigateTo(item.path)"
            >
              <span class="erp-quick-tile__title">{{ t(item.titleKey) }}</span>
              <span class="erp-quick-tile__arrow">→</span>
            </button>
          </div>
        </div>
      </div>
      <el-empty v-else :description="t('finance.empty')" />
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
  flex-wrap: wrap;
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

.finance-groups {
  display: grid;
  gap: 14px;
}

.finance-group {
  padding: 14px;
}

.finance-group__title {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--omni-text-secondary);
}

.erp-quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 10px;
}

.erp-quick-tile {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 12px 14px;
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
