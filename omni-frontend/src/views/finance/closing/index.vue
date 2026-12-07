<script setup lang="ts">
/** 期末关账与报表独立页：试算平衡、总账子账对账快照、关账执行与资产负债/利润表展示。 */
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import {
  closePeriod,
  getClosingStatus,
  getFinancialReport,
  getReconciliation,
  getTrialBalance,
  type FinancialReportView,
  type PeriodClosingView,
  type ReconciliationView,
  type TrialBalanceView,
} from '@/api/finance'
import { usePermissionStore } from '@/stores/permission'
import FinancialStatements from './FinancialStatements.vue'

const router = useRouter()
const { t } = useI18n()
const permissionStore = usePermissionStore()

const loading = ref(false)
const period = ref('2026-11')
const trial = ref<TrialBalanceView>()
const reconciliation = ref<ReconciliationView>()
const financialReport = ref<FinancialReportView>()
const closingStatus = ref<PeriodClosingView>()
const closingSubmitting = ref(false)
const reconciliationBasis = ref<'snapshot' | 'current'>('snapshot')
let closingRequestVersion = 0

const selectedClosing = computed(() => (closingStatus.value?.periodCode === period.value ? closingStatus.value : undefined))
const closingBatch = computed(() => selectedClosing.value?.batch)
const closingReconciliation = computed(() => closingBatch.value?.reconciliationSnapshot)
const currentReconciliation = computed(() => (reconciliation.value?.periodCode === period.value ? reconciliation.value : undefined))
const showingSnapshot = computed(() => reconciliationBasis.value === 'snapshot' && Boolean(closingReconciliation.value))
const displayedReconciliation = computed(() => (showingSnapshot.value ? closingReconciliation.value : currentReconciliation.value))
const waitingForCutoff = computed(() => selectedClosing.value?.periodStatus === 'OPEN' && selectedClosing.value.periodEnded === false)
const canSubmitClose = computed(() => (selectedClosing.value?.periodStatus === 'OPEN' && !waitingForCutoff.value)
  || (selectedClosing.value?.periodStatus === 'CLOSING' && closingBatch.value?.status === 'CHECKING'))
const canOpenStocktake = computed(() => permissionStore.hasPermission('finance:stocktake:list'))

watch(period, () => {
  reconciliationBasis.value = 'snapshot'
})

/** 按选定期间并发加载试算、对账、报表与关账状态。 */
async function loadClosing() {
  const selectedPeriod = period.value
  const version = ++closingRequestVersion
  loading.value = true
  try {
    const [trialResult, reconciliationResult, reportResult, closingResult] = await Promise.allSettled([
      getTrialBalance(selectedPeriod),
      getReconciliation(selectedPeriod),
      getFinancialReport(selectedPeriod),
      getClosingStatus(selectedPeriod),
    ])
    if (version !== closingRequestVersion || selectedPeriod !== period.value) return
    trial.value = trialResult.status === 'fulfilled' ? trialResult.value.data.data : undefined
    reconciliation.value = reconciliationResult.status === 'fulfilled' ? reconciliationResult.value.data.data : undefined
    financialReport.value = reportResult.status === 'fulfilled' ? reportResult.value.data.data : undefined
    if (closingResult.status === 'fulfilled') closingStatus.value = closingResult.value.data.data
  } finally {
    if (version === closingRequestVersion) loading.value = false
  }
}

async function submitClose() {
  const current = selectedClosing.value
  if (!current || !canSubmitClose.value || closingSubmitting.value) return
  closingSubmitting.value = true
  try {
    const { data } = await closePeriod(current.periodCode, current.batch?.batchKey ?? `UI-CLOSE-${current.periodCode}`)
    if (period.value === current.periodCode) {
      const batch = data.data
      const periodStatus = { CHECKING: 'CLOSING', BLOCKED: 'OPEN', CLOSED: 'CLOSED' } as const
      closingStatus.value = { ...current, periodStatus: periodStatus[batch.status], batch }
    }
  } finally {
    if (period.value === current.periodCode) await loadClosing()
    closingSubmitting.value = false
  }
}

function openPendingStocktakes() {
  if (!currentReconciliation.value || !canOpenStocktake.value) return
  void router.push({
    path: '/admin/finance/stocktake',
    query: { period: currentReconciliation.value.periodCode },
  })
}

onMounted(() => {
  void loadClosing()
})
</script>

<template>
  <!-- eslint-disable vue/first-attribute-linebreak, vue/multiline-html-element-content-newline -->
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeClosing') }}</h1>
      </div>
    </header>

    <el-card v-loading="loading" shadow="never" class="omni-bento-card">
      <div class="toolbar">
        <el-input v-model="period" style="width: 120px" />
        <el-button type="primary" @click="loadClosing">{{ t('financePage.load') }}</el-button>
        <el-button
          v-permission="'finance:closing:execute'"
          type="warning"
          :loading="closingSubmitting"
          :disabled="!canSubmitClose"
          @click="submitClose"
        >
          {{ t(closingBatch && closingBatch.status !== 'CLOSED' ? 'financePage.resumeClosing' : 'financePage.close') }}
        </el-button>
      </div>

      <div v-if="selectedClosing" class="closing-status" aria-live="polite">
        <el-descriptions :column="3" border>
          <el-descriptions-item :label="t('financePage.period')">{{ selectedClosing.periodCode }}</el-descriptions-item>
          <el-descriptions-item :label="t('financePage.periodStatus')">
            {{ t(`financeStatements.status.${selectedClosing.periodStatus}`) }}
          </el-descriptions-item>
          <el-descriptions-item v-if="closingBatch" :label="t('financePage.closingBatch')">
            {{ closingBatch.batchKey }}
          </el-descriptions-item>
          <el-descriptions-item v-if="closingBatch?.watermark" :label="t('financePage.closingWatermark')">
            {{ closingBatch.watermark }}
          </el-descriptions-item>
          <el-descriptions-item v-if="closingBatch?.closingVoucherId" :label="t('financePage.closingVoucher')">
            {{ closingBatch.closingVoucherId }}
          </el-descriptions-item>
          <el-descriptions-item v-if="closingBatch?.closedTime" :label="t('financePage.closedTime')">
            {{ closingBatch.closedTime }}
          </el-descriptions-item>
        </el-descriptions>
        <el-alert
          v-if="waitingForCutoff"
          :title="t('financePage.earliestClosingDate', { date: selectedClosing.earliestClosingDate })"
          type="info"
          :closable="false"
        />
        <el-alert
          v-if="closingBatch?.status === 'BLOCKED'"
          :title="t('financePage.closingBlocked')"
          :description="closingBatch.checkResult ?? undefined"
          type="warning"
          :closable="false"
        />
        <el-alert
          v-if="closingBatch?.status === 'CHECKING'"
          :title="t('financeStatements.status.CLOSING')"
          :description="closingBatch.checkResult ?? undefined"
          type="info"
          :closable="false"
        />
      </div>

      <el-descriptions v-if="trial" :column="3" border>
        <el-descriptions-item :label="t('financePage.debit')">{{ trial.totalDebit }}</el-descriptions-item>
        <el-descriptions-item :label="t('financePage.credit')">{{ trial.totalCredit }}</el-descriptions-item>
        <el-descriptions-item :label="t('financePage.balanced')">{{ trial.balanced }}</el-descriptions-item>
      </el-descriptions>

      <el-radio-group
        v-if="closingReconciliation"
        v-model="reconciliationBasis"
        :aria-label="t('financePage.reconciliationBasis')"
        class="mt"
      >
        <el-radio-button value="snapshot">{{ t('financePage.closingSnapshot') }}</el-radio-button>
        <el-radio-button value="current">{{ t('financePage.currentReconciliation') }}</el-radio-button>
      </el-radio-group>
      <h3 v-else-if="selectedClosing?.periodStatus === 'CLOSED' && currentReconciliation">
        {{ t('financePage.currentReconciliation') }}
      </h3>

      <el-table v-if="displayedReconciliation" :data="displayedReconciliation.items" border class="mt">
        <el-table-column prop="name" :label="t('financePage.item')" width="180" />
        <el-table-column prop="glAmount" :label="t('financePage.gl')" width="130" />
        <el-table-column prop="subledgerAmount" :label="t('financePage.subledger')" width="140" />
        <el-table-column prop="difference" :label="t('financePage.difference')" width="130" />
        <el-table-column prop="status" :label="t('financePage.status')" width="110" />
        <el-table-column prop="detail" :label="t('financePage.detail')" min-width="240">
          <template #default="{ row }">
            {{ row.detail }}
            <el-button
              v-if="!showingSnapshot && row.name === 'STOCKTAKE_CONTROL' && canOpenStocktake"
              link
              type="primary"
              @click="openPendingStocktakes"
            >
              {{ t('stocktakeResolution.openDetail') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <FinancialStatements
        v-if="financialReport?.periodCode === period"
        :key="financialReport.periodCode"
        :report="financialReport"
        class="mt"
      />
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.closing-status {
  display: grid;
  gap: 8px;
  margin-bottom: 12px;
}

.mt {
  margin-top: 12px;
}
</style>
