<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useI18n } from 'vue-i18n'
import {
  confirmProjectPayment,
  createProjectAdvance,
  createProjectReimbursement,
  listProjectAdvances,
  listProjectPayments,
  listProjectReimbursements,
  submitProjectPayment,
  type AdvanceView,
  type ProjectPaymentDocument,
  type ProjectPaymentView,
  type ReimbursementView,
} from '@/api/finance'
import { usePermissionStore } from '@/stores/permission'

interface PaymentRow {
  type: ProjectPaymentDocument
  id: string | number
  number: string
  amount: string
  status: string
  version: number
  advanceId?: string | number | null
  writeOff?: string
  outstanding?: string
  payable: string
  voucher?: string | number | null
  reference?: string | null
  payment?: ProjectPaymentView
}

const props = defineProps<{ projectId: string }>()
const { t } = useI18n()
const permissions = usePermissionStore()
const projectKey = 'financePage.projectPayment.'
const paymentKey = 'financePage.supplierPayment.'
const advances = ref<AdvanceView[]>([])
const reimbursements = ref<ReimbursementView[]>([])
const payments = ref<ProjectPaymentView[]>([])
const loading = ref(false)
const saving = ref(false)
const opened = ref(false)
const mode = ref<'advance' | 'reimbursement' | 'submit' | 'confirm'>('advance')
const selected = ref<PaymentRow>()
const form = reactive({ amount: '', advanceId: '', writeOff: '0', bank: '', reference: '', date: '' })
const canReadPayments = computed(() => permissions.hasPermission('finance:project-payment:list'))
const canUseBank = computed(() => mode.value === 'submit' || mode.value === 'confirm')
const amountPattern = /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/
const createTitle = computed(() => mode.value === 'advance' ? projectKey + 'newAdvance' : 'financePage.newReimbursement')
const dialogTitle = computed(() => canUseBank.value ? paymentKey + mode.value : createTitle.value)
const eligibleAdvances = computed(() => advances.value.filter(row => row.status === 'PAID' && /[1-9]/.test(row.outstandingAmount)))
let actionId = ''
let requestVersion = 0

function key(type: ProjectPaymentDocument, id: string | number) {
  return `${type}:${id}`
}

const rows = computed<PaymentRow[]>(() => {
  const bySource = new Map(payments.value.map(payment => [key(payment.documentType, payment.documentId), payment]))
  return [
    ...advances.value.map((advance): PaymentRow => ({
      type: 'PROJECT_ADVANCE', id: advance.id, number: advance.advanceNo, amount: advance.amount,
      status: advance.status, version: advance.version, outstanding: advance.outstandingAmount,
      payable: advance.amount, voucher: advance.voucherId, reference: advance.paymentRef,
      payment: bySource.get(key('PROJECT_ADVANCE', advance.id)),
    })),
    ...reimbursements.value.map((reimbursement): PaymentRow => ({
      type: 'PROJECT_REIMBURSEMENT', id: reimbursement.id, number: reimbursement.reimbursementNo,
      amount: reimbursement.amount, status: reimbursement.status, version: reimbursement.version,
      advanceId: reimbursement.advanceId, writeOff: reimbursement.writeOffAmount,
      payable: reimbursement.payableAmount, voucher: reimbursement.voucherId,
      payment: bySource.get(key('PROJECT_REIMBURSEMENT', reimbursement.id)),
    })),
  ]
})

const canSave = computed(() => {
  if (mode.value === 'confirm') return !!selected.value?.payment && !!form.date && !!form.reference.trim()
  if (mode.value === 'submit') return !!selected.value && !!form.bank.trim()
  const amount = form.amount.trim()
  if (!amountPattern.test(amount) || !/[1-9]/.test(amount)) return false
  if (mode.value === 'advance') return true
  const writeOff = form.writeOff.trim()
  return amountPattern.test(writeOff) && (!!form.advanceId || !/[1-9]/.test(writeOff))
})

function permissionFor(row: PaymentRow) {
  return row.type === 'PROJECT_ADVANCE' ? 'finance:advance:pay' : 'finance:reimbursement:pay'
}

const operationPermission = computed(() => {
  if (mode.value === 'submit') return 'finance:project-payment:submit'
  if (mode.value === 'confirm' && selected.value) return permissionFor(selected.value)
  return mode.value === 'advance' ? 'finance:advance:create' : 'finance:reimbursement:create'
})

function canSubmit(row: PaymentRow) {
  return canReadPayments.value && row.status === 'APPROVED' && /[1-9]/.test(row.payable)
    && (!row.payment || ['START_FAILED', 'REJECTED', 'CANCELLED'].includes(row.payment.status))
}

async function load() {
  const version = ++requestVersion
  loading.value = true
  try {
    const [advanceResponse, reimbursementResponse, paymentResponse] = await Promise.all([
      listProjectAdvances(props.projectId),
      listProjectReimbursements(props.projectId),
      canReadPayments.value ? listProjectPayments(props.projectId) : undefined,
    ])
    if (version !== requestVersion) return
    advances.value = advanceResponse.data.data
    reimbursements.value = reimbursementResponse.data.data
    payments.value = paymentResponse?.data.data ?? []
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

function newActionId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return 'PROJ-PAY-' + Array.from(bytes, value => value.toString(16).padStart(2, '0')).join('')
}

function open(operation: typeof mode.value, row?: PaymentRow) {
  mode.value = operation
  selected.value = row
  const payment = row?.payment
  actionId = operation === 'submit' && payment?.status === 'START_FAILED' && payment.approval
    ? payment.approval.actionId : newActionId()
  Object.assign(form, { amount: '', advanceId: '', writeOff: '0', bank: payment?.bankAccountCode ?? '', reference: '', date: '' })
  opened.value = true
}

async function save() {
  if (saving.value || !canSave.value) return
  saving.value = true
  try {
    const source = { actionId, projectId: props.projectId, amount: form.amount.trim() }
    const row = selected.value
    if (mode.value === 'advance') {
      await createProjectAdvance(source)
    } else if (mode.value === 'reimbursement') {
      await createProjectReimbursement({ ...source, advanceId: form.advanceId || undefined, writeOffAmount: form.writeOff.trim() })
    } else if (mode.value === 'submit' && row) {
      const version = row.payment?.status === 'START_FAILED' ? (row.payment.approval?.documentVersion ?? row.version) : row.version
      const { data } = await submitProjectPayment(row.type, row.id, { actionId, version, bankAccountCode: form.bank.trim() })
      if (data.data.status === 'START_FAILED') {
        ElMessage.warning(t(paymentKey + 'startFailed'))
        opened.value = false
        await load()
        return
      }
    } else if (row?.payment) {
      await confirmProjectPayment(row.type, row.id, {
        actionId, bankAccountCode: form.bank, paymentRef: form.reference.trim(), paymentDate: form.date, amount: row.payment.amount,
      })
    }
    ElMessage.success(t('common.success'))
    opened.value = false
    await load()
  } finally {
    saving.value = false
  }
}

watch(canReadPayments, () => {
  payments.value = []
  void load()
})
onMounted(load)
</script>

<template>
  <section>
    <div class="payment-toolbar">
      <el-button v-permission="'finance:advance:create'" @click="open('advance')">{{ t(projectKey + 'newAdvance') }}</el-button>
      <el-button v-permission="'finance:reimbursement:create'" @click="open('reimbursement')">{{ t('financePage.newReimbursement') }}</el-button>
      <el-button :loading="loading" @click="load">{{ t('common.refresh') }}</el-button>
    </div>
    <el-table v-loading="loading" :data="rows" :row-key="(row: PaymentRow) => key(row.type, row.id)" border>
      <el-table-column :label="t(projectKey + 'document')" min-width="185">
        <template #default="{ row }">{{ t(projectKey + row.type) }} · {{ row.number }}</template>
      </el-table-column>
      <el-table-column :label="t(projectKey + 'businessState')" min-width="128">
        <template #default="{ row }">{{ t(projectKey + 'states.' + row.status) }}</template>
      </el-table-column>
      <el-table-column prop="amount" :label="t('financePage.amount')" min-width="105" />
      <el-table-column prop="outstanding" :label="t(projectKey + 'advanceBalance')" min-width="118" />
      <el-table-column prop="advanceId" :label="t('financePage.advanceId')" min-width="175" />
      <el-table-column prop="writeOff" :label="t('financePage.writeOff')" min-width="94" />
      <el-table-column prop="payable" :label="t(projectKey + 'payable')" min-width="108" />
      <el-table-column :label="t(projectKey + 'paymentState')" min-width="144">
        <template #default="{ row }">
          <span v-if="row.payment">{{ t(paymentKey + 'states.' + row.payment.status) }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="t(paymentKey + 'referenceNo')" min-width="140">
        <template #default="{ row }">{{ row.payment?.paymentRef || row.reference }}</template>
      </el-table-column>
      <el-table-column :label="t(paymentKey + 'voucherId')" min-width="177">
        <template #default="{ row }">{{ row.payment?.cashVoucherId || row.voucher }}</template>
      </el-table-column>
      <el-table-column v-if="canReadPayments" :label="t('common.actions')" fixed="right" min-width="122">
        <template #default="{ row }">
          <el-button v-if="canSubmit(row)" v-permission="'finance:project-payment:submit'" link type="primary" @click="open('submit', row)">
            {{ t(paymentKey + (row.payment?.status === 'START_FAILED' ? 'retry' : 'submit')) }}
          </el-button>
          <el-button v-if="row.payment?.status === 'APPROVED'" v-permission="permissionFor(row)" link type="primary" @click="open('confirm', row)">
            {{ t(paymentKey + 'confirm') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="opened" :title="t(dialogTitle)" width="min(500px, 94vw)" :close-on-click-modal="false"
      :show-close="!saving" :close-on-press-escape="!saving"
    >
      <el-form :disabled="saving" label-position="top" @submit.prevent="save">
        <template v-if="!canUseBank">
          <el-form-item :label="t('financePage.amount')" required>
            <el-input v-model="form.amount" inputmode="decimal" maxlength="20" />
          </el-form-item>
          <template v-if="mode === 'reimbursement'">
            <el-form-item :label="t('financePage.advanceId')">
              <el-select v-model="form.advanceId" clearable filterable>
                <el-option
                  v-for="row in eligibleAdvances" :key="row.id" :value="String(row.id)"
                  :label="`${row.advanceNo} · ${row.outstandingAmount}`"
                />
              </el-select>
            </el-form-item>
            <el-form-item :label="t('financePage.writeOff')" required>
              <el-input v-model="form.writeOff" inputmode="decimal" maxlength="20" />
            </el-form-item>
          </template>
        </template>
        <template v-else-if="selected">
          <p>{{ selected.number }} · {{ selected.payment?.amount ?? selected.payable }} {{ selected.payment?.currencyCode }}</p>
          <el-form-item :label="t(paymentKey + 'bankAccount')" required>
            <el-input v-model="form.bank" maxlength="32" :readonly="mode === 'confirm' || selected.payment?.status === 'START_FAILED'" />
          </el-form-item>
          <template v-if="mode === 'confirm'">
            <el-form-item :label="t(paymentKey + 'referenceNo')" required>
              <el-input v-model="form.reference" maxlength="128" />
            </el-form-item>
            <el-form-item :label="t(paymentKey + 'paymentDate')" required>
              <el-date-picker v-model="form.date" type="date" value-format="YYYY-MM-DD" />
            </el-form-item>
          </template>
        </template>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="opened = false">{{ t('common.cancel') }}</el-button>
        <el-button v-permission="operationPermission" type="primary" :loading="saving" :disabled="!canSave" @click="save">
          {{ t(canUseBank ? paymentKey + mode : 'common.confirm') }}
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.payment-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
