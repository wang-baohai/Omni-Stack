<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import {
  previewTaxReconciliation, type TaxReconciliationInput, type TaxReconciliationReport, type TaxReconciliationTotals,
} from '@/api/tax'

const emit = defineEmits<{ openVoucher: [id: string] }>()
const { t } = useI18n()
const visible = ref(false)
const loading = ref(false)
const file = ref<File>()
const report = ref<TaxReconciliationReport>()
const differencesOnly = ref(false)
const rows = computed(() => report.value?.rows.filter(row => !differencesOnly.value || row.issues.length > 0) ?? [])
const sources = ['external', 'erpPosted', 'handoff'] as const

function selectFile(event: Event) {
  report.value = undefined
  file.value = (event.target as HTMLInputElement).files?.[0]
}

async function reconcile() {
  if (!file.value || loading.value) return
  report.value = undefined
  loading.value = true
  try {
    let input: TaxReconciliationInput
    try {
      const parsed: unknown = JSON.parse(await file.value.text())
      if (typeof parsed !== 'object' || parsed === null || !('scope' in parsed) || !('receipts' in parsed)) {
        ElMessage.warning(t('financeTax.reconciliation.invalidBatch'))
        return
      }
      input = parsed as TaxReconciliationInput
    } catch {
      ElMessage.warning(t('financeTax.reconciliation.invalidBatch'))
      return
    }
    report.value = (await previewTaxReconciliation(input)).data.data
    differencesOnly.value = report.value.status !== 'ALIGNED'
  } finally {
    loading.value = false
  }
}

function amountText(receipt: Omit<TaxReconciliationTotals, 'count'>) {
  return `${receipt.netAmount} / ${receipt.taxAmount} / ${receipt.grossAmount}`
}

function groupId(row: TaxReconciliationReport['summary'][number]) {
  return `${row.group.direction}:${row.group.kind}:${row.group.invoiceType}`
}

function downloadReport() {
  if (!report.value) return
  const data = JSON.stringify(report.value, null, 2)
  const url = URL.createObjectURL(new Blob([data], { type: 'application/json;charset=UTF-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = `tax-reconciliation-${report.value.scope.batchKey.replace(/[^\p{L}\p{N}._-]+/gu, '-')}.json`
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 0)
}
</script>

<template>
  <el-button v-permission="'finance:tax:read'" @click="visible = true">
    {{ $t('financeTax.reconciliation.title') }}
  </el-button>
  <el-dialog
    v-model="visible" :title="$t('financeTax.reconciliation.title')" width="min(1180px, 96vw)"
    :close-on-click-modal="!loading" :close-on-press-escape="!loading"
  >
    <el-form label-position="top" @submit.prevent="reconcile">
      <el-form-item :label="$t('financeTax.reconciliation.batchFile')">
        <input
          type="file" accept=".json,application/json" :aria-label="$t('financeTax.reconciliation.batchFile')"
          :disabled="loading" @change="selectFile"
        >
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="loading" :disabled="!file">
        {{ $t('financeTax.reconciliation.reconcile') }}
      </el-button>
      <el-button v-if="report" @click="downloadReport">{{ $t('financeTax.reconciliation.download') }}</el-button>
    </el-form>
    <section v-if="report" class="reconciliation-result">
      <el-alert
        :title="$t('financeTax.reconciliation.status.' + report.status)"
        :type="report.status === 'ALIGNED' ? 'success' : 'warning'" :closable="false"
      >
        <div v-for="issue in report.issues" :key="issue">{{ $t('financeTax.reconciliation.issues.' + issue) }}</div>
      </el-alert>
      <p>{{ report.scope.batchKey }} · {{ report.scope.legalEntityCode }} / {{ report.ledgerCode }} · {{ report.scope.accountingPeriod }}</p>
      <p v-if="report.handoff">
        {{ $t('financeTax.reconciliation.handoff') }} {{ report.handoff.reference }} ·
        {{ $t('financeTax.reconciliation.handoffStatus.' + report.handoff.status) }}
      </p>
      <el-table :data="report.summary" :row-key="groupId" border>
        <el-table-column :label="$t('financeTax.invoiceType')" min-width="158">
          <template #default="{ row }">
            {{ $t(row.group.direction === 'PURCHASE' ? 'financeTax.purchase' : 'financeTax.sale') }}
            · {{ row.group.invoiceType }} · {{ $t('financeTax.reconciliation.kind.' + row.group.kind) }}
          </template>
        </el-table-column>
        <el-table-column
          v-for="source in sources" :key="source" :label="$t('financeTax.reconciliation.' + source)" min-width="176"
        >
          <template #default="{ row }">
            <template v-if="row[source]">
              {{ $t('financeTax.reconciliation.count', { count: row[source].count }) }} · {{ amountText(row[source]) }}
            </template>
            <span v-else>—</span>
          </template>
        </el-table-column>
      </el-table>
      <p>{{ $t('financeTax.reconciliation.amountOrder') }} · {{ report.scope.currencyCode }}</p>
      <el-checkbox v-model="differencesOnly">{{ $t('financeTax.reconciliation.differencesOnly') }}</el-checkbox>
      <el-table :data="rows" row-key="externalReceiptNo" border max-height="460">
        <el-table-column prop="externalReceiptNo" :label="$t('financeTax.receiptNo')" min-width="165" />
        <el-table-column :label="$t('financeTax.reconciliation.external')" min-width="155">
          <template #default="{ row }">
            <template v-if="row.external">
              <div>{{ row.external.receiptVersion }} · {{ row.external.invoiceDate }}</div>
              <div>{{ amountText(row.external) }}</div>
            </template>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('financeTax.reconciliation.erpPosted')" min-width="205">
          <template #default="{ row }">
            <template v-if="row.erp">
              <div>{{ row.erp.receipt.receiptVersion }} · {{ row.erp.receipt.invoiceDate }}</div>
              <div>{{ amountText(row.erp.receipt) }}</div>
              <div>{{ $t('financeTax.status.' + row.erp.status) }} {{ row.erp.reason }}</div>
              <div v-if="row.erp.voucherId">
                <el-button
                  v-permission="'finance:voucher:list'" link type="primary" @click="emit('openVoucher', row.erp.voucherId)"
                >
                  {{ row.erp.voucherNo ?? row.erp.voucherId }}
                </el-button>
                {{ row.erp.voucherPeriod }}
              </div>
            </template>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('financeTax.reconciliation.findings')" min-width="200">
          <template #default="{ row }">
            <div v-for="issue in row.issues" :key="issue">{{ $t('financeTax.reconciliation.issues.' + issue) }}</div>
            <span v-if="row.issues.length === 0">{{ $t('financeTax.reconciliation.status.ALIGNED') }}</span>
          </template>
        </el-table-column>
      </el-table>
    </section>
  </el-dialog>
</template>

<style scoped>
.reconciliation-result {
  margin-top: 16px;
}
</style>
