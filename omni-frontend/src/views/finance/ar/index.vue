<script setup lang="ts">
/** 应收往来独立页：展示客户应收原额、账期/到期日、已收与未清余额台账，以及收款取消回滚入口。 */
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listArBalances, type ArBalanceView } from '@/api/finance'
import { cancelArReceipt, listArReceipts, type ArReceiptView } from '@/api/finance-credit'

const { t } = useI18n()

const loading = ref(false)
const arBalances = ref<ArBalanceView[]>([])
const arReceipts = ref<ArReceiptView[]>([])

/** 加载应收往来台账与收款单列表。 */
async function loadAr() {
  loading.value = true
  try {
    const [balRes, recRes] = await Promise.all([listArBalances(), listArReceipts()])
    arBalances.value = balRes.data.data ?? []
    arReceipts.value = recRes.data.data ?? []
  } finally {
    loading.value = false
  }
}

/** 取消已确认收款并回滚信控占用与应收核销。 */
async function handleCancelReceipt(row: ArReceiptView) {
  try {
    await ElMessageBox.confirm(
      t('financeCredit.cancelReceiptConfirm', { receiptNo: row.receiptNo }),
      t('financeCredit.cancelReceipt'),
      { type: 'warning' },
    )
    await cancelArReceipt(
      row.id,
      `UI-CANCEL-RCPT-${row.id}-${Date.now()}`,
      t('financeCredit.cancelReceiptReason'),
    )
    ElMessage.success(t('financeCredit.cancelReceiptSuccess'))
    await loadAr()
  } catch {
    /* 用户取消 */
  }
}

onMounted(() => {
  void loadAr()
})
</script>

<template>
  <div class="finance-page">
    <header class="omni-page-header">
      <div>
        <h1 class="omni-page-header__title">{{ t('common.financeAr') }}</h1>
      </div>
      <el-button :loading="loading" @click="loadAr">{{ t('common.refresh') }}</el-button>
    </header>

    <el-card shadow="never" class="omni-bento-card">
      <el-tabs>
        <el-tab-pane :label="t('financeCredit.arBalancesTab')">
          <el-table v-loading="loading" :data="arBalances" border>
            <el-table-column prop="partnerId" :label="t('financePage.partner')" width="120" />
            <el-table-column prop="currencyCode" :label="t('financePage.currency')" width="96" />
            <el-table-column prop="paymentTermCode" :label="t('financeCredit.paymentTerm')" width="110" />
            <el-table-column prop="dueDate" :label="t('financeCredit.dueDate')" width="120" />
            <el-table-column prop="originalAmount" :label="t('financePage.original')" width="130" />
            <el-table-column prop="receivedAmount" :label="t('financePage.received')" width="130" />
            <el-table-column prop="outstandingAmount" :label="t('financePage.outstanding')" width="130" />
            <el-table-column prop="status" :label="t('financePage.status')" min-width="110" />
          </el-table>
        </el-tab-pane>

        <el-tab-pane :label="t('financeCredit.arReceiptsTab')">
          <el-table v-loading="loading" :data="arReceipts" border>
            <el-table-column prop="receiptNo" :label="t('financeCredit.receiptNo')" min-width="160" />
            <el-table-column prop="ledgerCode" :label="t('financeCredit.ledgerCode')" width="120" />
            <el-table-column prop="partnerId" :label="t('financePage.partner')" width="110" />
            <el-table-column prop="currencyCode" :label="t('financePage.currency')" width="90" />
            <el-table-column prop="amount" :label="t('financePage.amount')" width="130" />
            <el-table-column prop="receiveDate" :label="t('financeCredit.receiveDate')" width="120" />
            <el-table-column prop="status" :label="t('financePage.status')" width="110" />
            <el-table-column :label="t('common.actions')" width="130" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-if="row.status === 'CONFIRMED'"
                  v-permission="'finance:receipt:cancel'"
                  size="small"
                  type="danger"
                  @click="handleCancelReceipt(row)"
                >
                  {{ t('financeCredit.cancelReceipt') }}
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped lang="scss">
.finance-page {
  display: grid;
  gap: 16px;
}
</style>
