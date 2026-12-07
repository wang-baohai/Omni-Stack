<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  getSupplierInvoice,
  listSupplierInvoiceExceptions,
  rematchSupplierInvoice,
  type SupplierInvoiceException,
  type SupplierInvoiceLine,
  type SupplierInvoiceView,
} from '@/api/finance'

const { t } = useI18n()
const differences = ref<SupplierInvoiceException[]>([])
const invoice = ref<SupplierInvoiceView>()
const lines = ref<SupplierInvoiceLine[]>([])
const approvalRef = ref('')
const reason = ref('')
const opened = ref(false)
const loading = ref(false)
const matching = ref(false)
const result = ref<SupplierInvoiceView>()
const prefix = 'financePage.invoiceMatch.'
const positiveDecimal = /^(?:0|[1-9]\d{0,12})(?:\.\d{1,6})?$/
let lastAttempt: { payload: string; requestId: string } | undefined

const canSubmit = computed(() => !!approvalRef.value.trim() && !!reason.value.trim() && lines.value.length > 0
  && lines.value.every(line => /^[1-9]\d{0,18}$/.test(line.poLineId.trim())
    && [line.quantity, line.unitPrice].every(value => positiveDecimal.test(value.trim()) && Number(value) > 0)))

async function loadDifferences() {
  loading.value = true
  try {
    const response = await listSupplierInvoiceExceptions()
    differences.value = response.data.data
  } finally {
    loading.value = false
  }
}

async function openCorrection(row: SupplierInvoiceException) {
  const { data } = await getSupplierInvoice(row.invoiceId)
  invoice.value = data.data
  lines.value = data.data.lines.map(line => ({
    poLineId: String(line.poLineId), quantity: line.quantity, unitPrice: line.unitPrice,
  }))
  approvalRef.value = ''
  reason.value = ''
  lastAttempt = undefined
  opened.value = true
}

function addLine() {
  lines.value.push({ poLineId: '', quantity: '', unitPrice: '' })
}

async function rematch() {
  if (!invoice.value || !canSubmit.value || matching.value) return
  const data = {
    version: invoice.value.version,
    approvalRef: approvalRef.value.trim(),
    reason: reason.value.trim(),
    lines: lines.value.map(({ poLineId, quantity, unitPrice }) => ({
      poLineId: poLineId.trim(), quantity: quantity.trim(), unitPrice: unitPrice.trim(),
    })),
  }
  const payload = JSON.stringify([invoice.value.id, data])
  if (!lastAttempt || lastAttempt.payload !== payload) {
    const bytes = crypto.getRandomValues(new Uint8Array(16))
    lastAttempt = {
      payload,
      requestId: 'INVOICE-REMATCH-' + Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join(''),
    }
  }
  matching.value = true
  try {
    const response = await rematchSupplierInvoice(invoice.value.id, { ...data, requestId: lastAttempt.requestId })
    result.value = response.data.data
    opened.value = false
    await loadDifferences()
  } finally {
    matching.value = false
  }
}

onMounted(loadDifferences)
</script>

<template>
  <div>
    <el-button :loading="loading" @click="loadDifferences">{{ t('common.refresh') }}</el-button>
    <el-alert
      v-if="result"
      class="match-result"
      :title="result.voucherId
        ? t(prefix + 'posted', { number: result.invoiceNo, voucher: result.voucherId })
        : t(prefix + 'stillOpen', { number: result.invoiceNo })"
      :type="result.voucherId ? 'success' : 'warning'"
      :closable="false"
    />
    <el-table v-loading="loading" :data="differences" row-key="id">
      <el-table-column prop="invoiceId" :label="t(prefix + 'invoiceId')" width="210" />
      <el-table-column :label="t('financePage.status')" width="125">
        <template #default="{ row }">{{ t(prefix + (row.status === 'OPEN' ? 'open' : 'resolved')) }}</template>
      </el-table-column>
      <el-table-column prop="detail" :label="t('financePage.difference')" min-width="240" />
      <el-table-column width="150">
        <template #default="{ row }">
          <el-button v-if="row.status === 'OPEN'" v-permission="'finance:invoice:rematch'" link type="primary" @click="openCorrection(row)">
            {{ t(prefix + 'correct') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="opened" :title="t(prefix + 'correct')" width="min(800px, 95vw)" :close-on-click-modal="false" :close-on-press-escape="!matching" :show-close="!matching">
      <template v-if="invoice">
        <p>{{ t(prefix + 'source', { invoice: invoice.invoiceNo, po: invoice.poId }) }}</p>
        <el-form :disabled="matching || invoice.status !== 'EXCEPTION'" label-position="top" @submit.prevent="rematch">
          <el-form-item :label="t(prefix + 'approvalRef')" required>
            <el-input v-model="approvalRef" :maxlength="128" />
          </el-form-item>
          <el-form-item :label="t('financePage.reason')" required>
            <el-input v-model="reason" type="textarea" :maxlength="500" />
          </el-form-item>
          <el-table :data="lines">
            <el-table-column :label="t(prefix + 'poLineId')" min-width="170">
              <template #default="{ row }">
                <el-input v-model="row.poLineId" :aria-label="t(prefix + 'poLineId')" inputmode="numeric" />
              </template>
            </el-table-column>
            <el-table-column :label="t(prefix + 'quantity')" min-width="120">
              <template #default="{ row }">
                <el-input v-model="row.quantity" :aria-label="t(prefix + 'quantity')" inputmode="decimal" />
              </template>
            </el-table-column>
            <el-table-column :label="t(prefix + 'unitPrice')" min-width="135">
              <template #default="{ row }">
                <el-input v-model="row.unitPrice" :aria-label="t(prefix + 'unitPrice')" inputmode="decimal" />
              </template>
            </el-table-column>
            <el-table-column width="92">
              <template #default="{ $index }">
                <el-button link type="danger" @click="lines.splice($index, 1)">{{ t('common.delete') }}</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-button link type="primary" :disabled="lines.length >= 200" @click="addLine">{{ t(prefix + 'addLine') }}</el-button>
        </el-form>
      </template>
      <template #footer>
        <el-button :disabled="matching" @click="opened = false">{{ t('common.cancel') }}</el-button>
        <el-button
          v-permission="'finance:invoice:rematch'" type="primary"
          :loading="matching" :disabled="!canSubmit || invoice?.status !== 'EXCEPTION'" @click="rematch"
        >
          {{ t(prefix + 'rematch') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.match-result {
  margin: 12px 0;
}
</style>
