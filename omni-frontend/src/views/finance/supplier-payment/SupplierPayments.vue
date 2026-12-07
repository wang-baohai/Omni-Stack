<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import {
  confirmSupplierPayment,
  createSupplierPayment,
  getSupplierPayment,
  listSupplierPayments,
  submitSupplierPayment,
  type SupplierPaymentView,
} from '@/api/finance'

const { t } = useI18n()
const key = 'financePage.supplierPayment.'
const payments = ref<SupplierPaymentView[]>([])
const page = ref(1)
const pageSize = 10
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const opened = ref(false)
const mode = ref<'create' | 'submit' | 'confirm'>('create')
const selected = ref<SupplierPaymentView>()
const form = reactive({ invoiceId: '', amount: '', bankAccountCode: '', referenceNo: '', paymentDate: '' })
let actionId = ''

const canSave = computed(() => {
  if (mode.value === 'create') {
    const amount = form.amount.trim()
    return /^[1-9]\d{0,18}$/.test(form.invoiceId.trim()) && /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount)
      && /[1-9]/.test(amount)
  }
  if (mode.value === 'confirm') return !!form.paymentDate && !!form.referenceNo.trim()
  return !!form.bankAccountCode.trim()
})
const permission = computed(() => `finance:payment:${mode.value}`)

function newActionId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return 'SUP-PAY-' + Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('')
}

async function loadPayments() {
  loading.value = true
  try {
    const { data } = await listSupplierPayments(page.value, pageSize)
    payments.value = data.data.records
    total.value = data.data.total
  } finally {
    loading.value = false
  }
}

function openCreate() {
  selected.value = undefined
  mode.value = 'create'
  actionId = newActionId()
  form.invoiceId = ''
  form.amount = ''
  opened.value = true
}

function canSubmit(row: SupplierPaymentView) {
  return ['APPLIED', 'START_FAILED', 'REJECTED', 'CANCELLED', 'FAILED'].includes(row.status)
}

async function openPayment(row: SupplierPaymentView, operation: 'submit' | 'confirm') {
  const { data } = await getSupplierPayment(row.id)
  selected.value = data.data
  if (operation === 'submit' ? !canSubmit(data.data) : data.data.status !== 'APPROVED') {
    await loadPayments()
    return
  }
  mode.value = operation
  actionId = data.data.status === 'START_FAILED' && data.data.approval
    ? data.data.approval.actionId
    : newActionId()
  form.bankAccountCode = data.data.bankAccountCode ?? ''
  form.referenceNo = ''
  form.paymentDate = ''
  opened.value = true
}

async function save() {
  if (saving.value || !canSave.value) return
  saving.value = true
  try {
    if (mode.value === 'create') {
      await createSupplierPayment({ requestId: actionId, invoiceId: form.invoiceId.trim(), amount: form.amount.trim() })
      page.value = 1
    } else if (selected.value && mode.value === 'submit') {
      const { data } = await submitSupplierPayment(selected.value.id, {
        actionId,
        version: selected.value.status === 'START_FAILED'
          ? (selected.value.approval?.documentVersion ?? selected.value.version)
          : selected.value.version,
        bankAccountCode: form.bankAccountCode.trim(),
      })
      if (data.data.status === 'START_FAILED') ElMessage.warning(t(key + 'startFailed'))
      else ElMessage.success(t('common.success'))
    } else if (selected.value) {
      await confirmSupplierPayment(selected.value.id, {
        bankAccountCode: form.bankAccountCode,
        referenceNo: form.referenceNo.trim(),
        paymentDate: form.paymentDate,
      })
      ElMessage.success(t('common.success'))
    }
    opened.value = false
    await loadPayments()
  } finally {
    saving.value = false
  }
}

onMounted(loadPayments)
</script>

<template>
  <section>
    <div class="payment-toolbar">
      <el-button v-permission="'finance:payment:create'" type="primary" @click="openCreate">
        {{ t(key + 'create') }}
      </el-button>
      <el-button :loading="loading" @click="loadPayments">{{ t('common.refresh') }}</el-button>
    </div>

    <el-table v-loading="loading" :data="payments" row-key="id" border>
      <el-table-column prop="paymentNo" :label="t(key + 'paymentNo')" min-width="178" />
      <el-table-column prop="invoiceId" :label="t('financePage.invoiceMatch.invoiceId')" min-width="172" />
      <el-table-column :label="t('financePage.amount')" min-width="110">
        <template #default="{ row }">{{ row.currencyCode }} {{ row.amount }}</template>
      </el-table-column>
      <el-table-column :label="t('financePage.status')" min-width="130">
        <template #default="{ row }">{{ t(key + 'states.' + row.status) }}</template>
      </el-table-column>
      <el-table-column prop="referenceNo" :label="t(key + 'referenceNo')" min-width="135" />
      <el-table-column prop="voucherId" :label="t(key + 'voucherId')" min-width="172" />
      <el-table-column :label="t('common.actions')" min-width="146">
        <template #default="{ row }">
          <el-button v-if="canSubmit(row)" v-permission="'finance:payment:submit'" link type="primary" @click="openPayment(row, 'submit')">
            {{ t(key + (row.status === 'START_FAILED' ? 'retry' : 'submit')) }}
          </el-button>
          <el-button v-if="row.status === 'APPROVED'" v-permission="'finance:payment:confirm'" link type="primary" @click="openPayment(row, 'confirm')">
            {{ t(key + 'confirm') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      v-if="total > pageSize" v-model:current-page="page" :page-size="pageSize" :total="total"
      layout="prev, pager, next" class="payment-toolbar payment-pagination" @current-change="loadPayments"
    />

    <el-dialog v-model="opened" :title="t(key + mode)" width="min(500px, 94vw)" :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving">
      <el-form :disabled="saving" label-position="top" @submit.prevent="save">
        <template v-if="mode === 'create'">
          <el-form-item :label="t('financePage.invoiceMatch.invoiceId')" required>
            <el-input v-model="form.invoiceId" inputmode="numeric" maxlength="19" />
          </el-form-item>
          <el-form-item :label="t('financePage.amount')" required>
            <el-input v-model="form.amount" inputmode="decimal" maxlength="20" />
          </el-form-item>
        </template>
        <template v-else-if="selected">
          <p>{{ selected.paymentNo }} · {{ selected.currencyCode }} {{ selected.amount }}</p>
          <el-form-item :label="t(key + 'bankAccount')" required>
            <el-input v-model="form.bankAccountCode" maxlength="32" :readonly="mode === 'confirm' || selected.status === 'START_FAILED'" />
          </el-form-item>
          <template v-if="mode === 'confirm'">
            <el-form-item :label="t(key + 'referenceNo')" required>
              <el-input v-model="form.referenceNo" maxlength="64" />
            </el-form-item>
            <el-form-item :label="t(key + 'paymentDate')" required>
              <el-date-picker v-model="form.paymentDate" type="date" value-format="YYYY-MM-DD" />
            </el-form-item>
          </template>
        </template>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="opened = false">{{ t('common.cancel') }}</el-button>
        <el-button v-permission="permission" type="primary" :loading="saving" :disabled="!canSave" @click="save">
          {{ t(key + mode) }}
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.payment-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.payment-pagination {
  margin-top: 12px;
}
</style>
